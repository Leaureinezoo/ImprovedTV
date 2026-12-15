package app.improvedtv.feature.series

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.model.TitleDetails
import app.improvedtv.core.catalog.DisplayNames
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.catalog.Episodes
import app.improvedtv.core.model.Episode
import app.improvedtv.core.userdata.EpisodeRef
import app.improvedtv.core.userdata.ResumeKind
import app.improvedtv.core.userdata.ResumePoint
import app.improvedtv.core.xtream.StreamUrls
import app.improvedtv.core.xtream.XtreamException
import app.improvedtv.player.NowPlaying
import app.improvedtv.player.PlayKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SeriesUi {
    data object Loading : SeriesUi
    data class Failed(val message: String) : SeriesUi
    data class Loaded(
        val seasons: List<Pair<Int, List<Episode>>>,
        val selectedSeason: Int,
        val progress: Map<Long, ResumePoint>,
        /** Dernier épisode regardé, s'il n'est pas terminé (« Reprendre S1 E3 »). */
        val resume: ResumePoint?,
        /** Dernier épisode regardé terminé : le suivant (« Épisode suivant S1 E4 »), null après le dernier. */
        val next: Episode? = null,
        /** Fiche de la série chez le fournisseur (résumé, genre, note…) ; vide si elle n'en a pas. */
        val details: TitleDetails = TitleDetails(),
        val favorite: Boolean = false,
    ) : SeriesUi
}

/** Écran d'une série : saisons et épisodes (chargés à la demande chez le fournisseur), reprises, épisode suivant. */
class SeriesViewModel(private val c: AppContainer, private val series: ItemRow) : ViewModel() {
    private val _ui = MutableStateFlow<SeriesUi>(SeriesUi.Loading)
    val ui: StateFlow<SeriesUi> = _ui.asStateFlow()
    private var episodes: List<Episode> = emptyList()
    private var loading: Job? = null

    init {
        load()
        viewModelScope.launch { c.resumeVersion.drop(1).collect { refreshProgress() } }
    }

    fun retry() = load()

    fun toggleFavorite() {
        val playlistId = activeId() ?: return
        val loaded = _ui.value as? SeriesUi.Loaded ?: return
        val favorite = !loaded.favorite
        _ui.update { if (it is SeriesUi.Loaded) it.copy(favorite = favorite) else it }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.userData.setFavorite(playlistId, CatalogKind.SERIES, series.id, favorite) }
            c.notifyFavoritesChanged()
        }
    }

    fun selectSeason(season: Int) = _ui.update { if (it is SeriesUi.Loaded) it.copy(selectedSeason = season) else it }

    /** Épisode suivant de cette série (fin de lecture), null après le dernier. */
    fun nextAfter(episodeId: Long): Episode? = Episodes.next(episodes, episodeId)

    /** Épisode à ouvrir : reprise à la position enregistrée, sauf [fromStart] ou épisode terminé. */
    suspend fun nowPlaying(episode: Episode, fromStart: Boolean): NowPlaying? = withContext(Dispatchers.IO) {
        val playlistId = activeId() ?: return@withContext null
        val credentials = c.credentials(playlistId) ?: return@withContext null
        val resume = c.userData.resumePoint(playlistId, ResumeKind.EPISODE, episode.id)
        NowPlaying(
            itemId = episode.id,
            title = "${DisplayNames.clean(series.name, c.languages.rules()).title} · S${episode.season} E${episode.number}",
            url = StreamUrls.episode(credentials, episode.id, episode.containerExtension),
            kind = PlayKind.EPISODE,
            startPositionMs = if (fromStart || resume == null || resume.finished) 0 else resume.positionMs,
            episode = EpisodeRef(series.id, episode.season, episode.number, episode.title, episode.containerExtension),
        )
    }

    /** Épisode correspondant à une reprise (bouton « Reprendre »). */
    fun episodeOf(resume: ResumePoint): Episode? = episodes.firstOrNull { it.id == resume.itemId }

    private fun activeId(): Long? = c.playlistsState.value?.firstOrNull { it.isActive }?.id

    private fun load() {
        loading?.cancel()
        _ui.value = SeriesUi.Loading
        loading = viewModelScope.launch {
            val playlistId = activeId() ?: return@launch
            _ui.value = try {
                val info = c.seriesInfo(playlistId, series.id)
                episodes = info.episodes
                val favorite = withContext(Dispatchers.IO) { series.id in c.userData.favorites(playlistId, CatalogKind.SERIES) }
                val (progress, resume) = withContext(Dispatchers.IO) { readProgress(playlistId) }
                val next = nextToWatch(progress)
                val seasons = Episodes.bySeason(episodes)
                val wanted = resume?.episode?.season ?: next?.season
                val season = wanted?.takeIf { s -> seasons.any { it.first == s } } ?: seasons.firstOrNull()?.first ?: 0
                SeriesUi.Loaded(seasons, season, progress, resume, next, info.details, favorite)
            } catch (e: CancellationException) {
                throw e
            } catch (e: XtreamException) {
                SeriesUi.Failed("Impossible de charger les épisodes : ${e.reason}")
            } catch (e: Exception) {
                SeriesUi.Failed("Impossible de charger les épisodes.")
            }
        }
    }

    /** Reprises de la série ; « Reprendre » vaut pour le dernier épisode regardé, s'il n'est pas terminé. */
    private fun readProgress(playlistId: Long): Pair<Map<Long, ResumePoint>, ResumePoint?> {
        val progress = c.userData.episodeProgress(playlistId, series.id)
        val resume = lastWatched(progress)?.takeIf { !it.finished && it.positionMs > 0 }
        return progress to resume
    }

    private fun lastWatched(progress: Map<Long, ResumePoint>): ResumePoint? = progress.values.maxByOrNull { it.updatedAtEpochSeconds }

    /** Dernier épisode regardé terminé : celui qui le suit. */
    private fun nextToWatch(progress: Map<Long, ResumePoint>): Episode? =
        lastWatched(progress)?.takeIf { it.finished }?.let { Episodes.next(episodes, it.itemId) }

    private fun refreshProgress() {
        val playlistId = activeId() ?: return
        viewModelScope.launch {
            val (progress, resume) = withContext(Dispatchers.IO) { readProgress(playlistId) }
            _ui.update { if (it is SeriesUi.Loaded) it.copy(progress = progress, resume = resume, next = nextToWatch(progress)) else it }
        }
    }
}
