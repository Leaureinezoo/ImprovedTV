package app.improvedtv.core.apple

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.DisplayNames
import app.improvedtv.core.catalog.Episodes
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.model.Episode
import app.improvedtv.core.model.SeriesInfo
import app.improvedtv.core.model.TitleDetails
import app.improvedtv.core.userdata.EpisodeRef
import app.improvedtv.core.userdata.ResumeKind
import app.improvedtv.core.userdata.ResumePoint
import app.improvedtv.core.xtream.StreamUrls
import app.improvedtv.core.xtream.XtreamException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/** Catégorie de films ou de séries : Reprendre, Ajoutés récemment, Favoris, puis celles du fournisseur. */
data class VodCategoryItem(val id: String, val name: String)

/** Affiche d'une grille : titre nettoyé, badge, avancement (reprise d'un film ou de la série). */
data class PosterItem(
    val id: Long,
    val series: Boolean,
    val title: String,
    val quality: String?,
    val posterUrl: String?,
    val progress: Float?,
)

/** Fiche d'un film. [resumeMs] : position de reprise (null : depuis le début). */
data class MovieSheet(
    val id: Long,
    val title: String,
    val quality: String?,
    val posterUrl: String?,
    val details: TitleDetails,
    val resumeMs: Long?,
    val progress: Float?,
    val isFavorite: Boolean,
)

/** Épisode d'une série, avec son avancement. */
data class EpisodeItem(
    val id: Long,
    val season: Int,
    val number: Int,
    val title: String,
    val imageUrl: String?,
    val durationMinutes: Int?,
    val containerExtension: String?,
    val progress: Float?,
    val finished: Boolean,
    val resumeMs: Long?,
)

/** Fiche d'une série : saisons, épisodes, épisode à reprendre ou suivant. */
data class SeriesSheet(
    val id: Long,
    val title: String,
    val posterUrl: String?,
    val details: TitleDetails,
    val seasons: List<Int>,
    val episodes: List<EpisodeItem>,
    val resume: EpisodeItem?,
    val next: EpisodeItem?,
    val isFavorite: Boolean,
)

/** Résultats de recherche regroupés. */
data class SearchResults(val channels: List<ChannelItem>, val movies: List<PosterItem>, val series: List<PosterItem>)

/**
 * Films, séries, reprises, recherche et programme pour l'app Apple TV (étape 2). Mêmes règles qu'Android :
 * Reprendre, Ajoutés récemment, Favoris en tête ; reprise ignorée à partir de 95 % ; épisode suivant après le
 * dernier épisode terminé.
 */
@OptIn(ExperimentalAtomicApi::class)
class AppleVod internal constructor(private val core: AppleCore) {
    private val seriesCache = AtomicReference<Map<Pair<Long, Long>, SeriesInfo>>(emptyMap())
    private val detailsCache = AtomicReference<Map<Pair<Long, Long>, TitleDetails>>(emptyMap())

    private fun kindOf(series: Boolean) = if (series) CatalogKind.SERIES else CatalogKind.MOVIE

    fun categories(playlistId: Long, series: Boolean): List<VodCategoryItem> = buildList {
        val kind = kindOf(series)
        val resumeKind = if (series) ResumeKind.EPISODE else ResumeKind.MOVIE
        if (core.userData.continueWatching(playlistId, resumeKind, limit = 1).isNotEmpty()) add(VodCategoryItem(RESUME, "Reprendre"))
        add(VodCategoryItem(RECENT, "Ajoutés récemment"))
        if (core.userData.favorites(playlistId, kind).isNotEmpty()) add(VodCategoryItem(AppleCore.FAVORITES, "Favoris"))
        core.filter.shown(playlistId, kind).forEach { add(VodCategoryItem(it.id, it.name)) }
    }

    fun posters(playlistId: Long, series: Boolean, categoryId: String, offset: Int, limit: Int): List<PosterItem> {
        val kind = kindOf(series)
        val items: List<ItemRow> = when (categoryId) {
            RESUME -> {
                val resume = core.userData.continueWatching(playlistId, if (series) ResumeKind.EPISODE else ResumeKind.MOVIE, limit = RESUME_LIMIT)
                val ids = (if (series) resume.mapNotNull { it.episode?.seriesId } else resume.map { it.itemId }).distinct()
                core.catalogStore.itemsByIds(playlistId, kind, ids.drop(offset).take(limit))
            }
            RECENT -> {
                val generation = core.catalogStore.state(playlistId, kind)?.generation ?: return emptyList()
                core.catalogStore.recentlyAdded(
                    playlistId, kind, core.languages.keptLanguages(), offset.toLong(), limit.toLong(), generation, core.languages.noLanguageShown(),
                )
            }
            AppleCore.FAVORITES -> core.catalogStore.itemsByIds(playlistId, kind, core.userData.favorites(playlistId, kind).drop(offset).take(limit))
            else -> core.catalogStore.items(playlistId, kind, categoryId, offset.toLong(), limit.toLong())
        }
        return posterItems(playlistId, series, items)
    }

    private fun posterItems(playlistId: Long, series: Boolean, items: List<ItemRow>): List<PosterItem> {
        val rules = core.languages.rules()
        val seriesResume = if (series) {
            core.userData.continueWatching(playlistId, ResumeKind.EPISODE, limit = RESUME_LIMIT).associateBy { it.episode?.seriesId }
        } else {
            emptyMap()
        }
        return items.map { item ->
            val name = DisplayNames.clean(item.name, rules)
            val resume = if (series) seriesResume[item.id] else core.userData.resumePoint(playlistId, ResumeKind.MOVIE, item.id)
            PosterItem(item.id, series, name.title, name.quality, item.imageUrl, resume?.takeIf { !it.finished }?.fraction)
        }
    }

    @Throws(Exception::class)
    suspend fun movie(playlistId: Long, movieId: Long): MovieSheet? = withContext(Dispatchers.IO) {
        val item = core.catalogStore.itemsByIds(playlistId, CatalogKind.MOVIE, listOf(movieId)).firstOrNull() ?: return@withContext null
        val details = runCatching { details(playlistId, movieId) }.getOrDefault(TitleDetails())
        val resume = core.userData.resumePoint(playlistId, ResumeKind.MOVIE, movieId)?.takeIf { !it.finished && it.positionMs > 0 }
        val name = DisplayNames.clean(item.name, core.languages.rules())
        MovieSheet(
            movieId, name.title, name.quality, details.posterUrl ?: item.imageUrl, details, resume?.positionMs, resume?.fraction,
            movieId in core.userData.favorites(playlistId, CatalogKind.MOVIE),
        )
    }

    @Throws(Exception::class)
    suspend fun series(playlistId: Long, seriesId: Long): SeriesSheet? = withContext(Dispatchers.IO) {
        val item = core.catalogStore.itemsByIds(playlistId, CatalogKind.SERIES, listOf(seriesId)).firstOrNull() ?: return@withContext null
        val info = seriesInfo(playlistId, seriesId)
        val progress = core.userData.episodeProgress(playlistId, seriesId)
        val episodes = info.episodes.map { it.toItem(progress[it.id]) }
        val last = progress.values.maxByOrNull { it.updatedAtEpochSeconds }
        val resume = last?.takeIf { !it.finished && it.positionMs > 0 }?.let { r -> episodes.firstOrNull { it.id == r.itemId } }
        val next = when {
            resume != null -> null
            last != null && last.finished -> Episodes.next(info.episodes, last.itemId)?.let { e -> episodes.firstOrNull { it.id == e.id } }
            else -> episodes.firstOrNull()
        }
        SeriesSheet(
            seriesId, DisplayNames.clean(item.name, core.languages.rules()).title, info.details.posterUrl ?: item.imageUrl, info.details,
            info.seasons, episodes, resume, next, seriesId in core.userData.favorites(playlistId, CatalogKind.SERIES),
        )
    }

    /** Épisode qui suit [episodeId] (enchaînement automatique), ou null en fin de série. */
    @Throws(Exception::class)
    suspend fun nextEpisode(playlistId: Long, seriesId: Long, episodeId: Long): EpisodeItem? = withContext(Dispatchers.IO) {
        val info = seriesInfo(playlistId, seriesId)
        Episodes.next(info.episodes, episodeId)?.toItem(null)
    }

    fun setFavorite(playlistId: Long, series: Boolean, id: Long, favorite: Boolean) =
        core.userData.setFavorite(playlistId, kindOf(series), id, favorite)

    @Throws(Exception::class)
    suspend fun movieUrl(playlistId: Long, movieId: Long): String? = withContext(Dispatchers.IO) {
        val credentials = core.session.credentials(playlistId) ?: return@withContext null
        val item = core.catalogStore.itemsByIds(playlistId, CatalogKind.MOVIE, listOf(movieId)).firstOrNull() ?: return@withContext null
        StreamUrls.vod(credentials, movieId, item.containerExtension)
    }

    @Throws(Exception::class)
    suspend fun episodeUrl(playlistId: Long, episode: EpisodeItem): String? = withContext(Dispatchers.IO) {
        val credentials = core.session.credentials(playlistId) ?: return@withContext null
        StreamUrls.episode(credentials, episode.id, episode.containerExtension)
    }

    fun saveMovieProgress(playlistId: Long, movieId: Long, positionMs: Long, durationMs: Long) =
        core.userData.saveMovieProgress(playlistId, movieId, positionMs, durationMs)

    fun saveEpisodeProgress(playlistId: Long, seriesId: Long, episode: EpisodeItem, positionMs: Long, durationMs: Long) =
        core.userData.saveEpisodeProgress(
            playlistId, episode.id, EpisodeRef(seriesId, episode.season, episode.number, episode.title, episode.containerExtension), positionMs, durationMs,
        )

    /** En arrière-plan : le catalogue peut être très gros (l'interface ne se fige pas pendant la frappe). */
    @Throws(Exception::class)
    suspend fun search(playlistId: Long, query: String): SearchResults = withContext(Dispatchers.IO) { searchNow(playlistId, query) }

    /** Diagnostic affiché quand une recherche ne trouve rien. */
    @Throws(Exception::class)
    suspend fun searchDiagnostics(playlistId: Long, query: String): String =
        withContext(Dispatchers.IO) { core.catalogSearch.diagnostics(playlistId, query) }

    private fun searchNow(playlistId: Long, query: String): SearchResults {
        if (query.trim().length < 2) return SearchResults(emptyList(), emptyList(), emptyList())
        val hits = core.catalogSearch.searchGrouped(playlistId, query, perKind = 30)
        val channels = core.channelItemsByIds(playlistId, hits.channels.map { it.itemId }, withGuide = false)
        val movies = posterItems(playlistId, false, core.catalogStore.itemsByIds(playlistId, CatalogKind.MOVIE, hits.movies.map { it.itemId }))
        val series = posterItems(playlistId, true, core.catalogStore.itemsByIds(playlistId, CatalogKind.SERIES, hits.series.map { it.itemId }))
        return SearchResults(channels, movies, series)
    }

    /** Programme d'une chaîne : de 2 h avant à 24 h après ; à défaut, le guide court du fournisseur. */
    @Throws(Exception::class)
    suspend fun programme(playlistId: Long, streamId: Long, epgChannelId: String?): List<ProgrammeLine> = withContext(Dispatchers.IO) {
        val now = core.nowEpochSeconds()
        val fromGuide = epgChannelId?.let { core.epgStore.programmes(playlistId, it, now - 2 * 3600, now + 24 * 3600) }.orEmpty()
        val rows = fromGuide.ifEmpty {
            runCatching {
                val credentials = core.session.credentials(playlistId) ?: return@runCatching emptyList()
                core.clientFor(credentials).shortEpg(streamId, 10)
            }.getOrDefault(emptyList())
        }
        rows.distinctBy { it.startEpochSeconds }.sortedBy { it.startEpochSeconds }
            .map { ProgrammeLine(it.title, it.startEpochSeconds, it.stopEpochSeconds, it.description) }
    }

    private fun Episode.toItem(resume: ResumePoint?) = EpisodeItem(
        id, season, number, title, imageUrl, durationMinutes, containerExtension,
        resume?.fraction, resume?.finished == true, resume?.takeIf { !it.finished && it.positionMs > 0 }?.positionMs,
    )

    private suspend fun seriesInfo(playlistId: Long, seriesId: Long): SeriesInfo {
        seriesCache.load()[playlistId to seriesId]?.let { return it }
        val credentials = core.session.credentials(playlistId) ?: throw XtreamException("Mot de passe introuvable.")
        val info = core.clientFor(credentials).seriesInfo(seriesId)
        update(seriesCache, playlistId to seriesId, info)
        return info
    }

    private suspend fun details(playlistId: Long, movieId: Long): TitleDetails {
        detailsCache.load()[playlistId to movieId]?.let { return it }
        val credentials = core.session.credentials(playlistId) ?: throw XtreamException("Mot de passe introuvable.")
        val details = core.clientFor(credentials).vodInfo(movieId)
        update(detailsCache, playlistId to movieId, details)
        return details
    }

    private fun <V> update(cache: AtomicReference<Map<Pair<Long, Long>, V>>, key: Pair<Long, Long>, value: V) {
        while (true) {
            val current = cache.load()
            val next = (current + (key to value)).let { if (it.size > CACHE_SIZE) it.entries.drop(it.size - CACHE_SIZE).associate { e -> e.key to e.value } else it }
            if (cache.compareAndSet(current, next)) return
        }
    }

    companion object {
        const val RESUME = "__reprendre__"
        const val RECENT = "__recents__"
        private const val RESUME_LIMIT = 200
        private const val CACHE_SIZE = 30
    }
}
