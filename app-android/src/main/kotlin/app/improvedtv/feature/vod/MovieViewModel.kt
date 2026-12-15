package app.improvedtv.feature.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.model.TitleDetails
import app.improvedtv.core.userdata.ResumeKind
import app.improvedtv.core.userdata.ResumePoint
import app.improvedtv.player.NowPlaying
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [details] null : le fournisseur n'a pas répondu ; la fiche montre ce qu'on a et la lecture reste possible. */
data class MovieUi(val loading: Boolean = true, val details: TitleDetails? = null, val resume: ResumePoint? = null, val favorite: Boolean = false)

/** Fiche d'un film (mise en page B) : infos du fournisseur, reprise, favori, lecture. */
class MovieViewModel(private val c: AppContainer, val row: PosterRow) : ViewModel() {
    private val _ui = MutableStateFlow(MovieUi(resume = row.resume))
    val ui: StateFlow<MovieUi> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            val playlistId = activeId() ?: return@launch _ui.update { it.copy(loading = false) }
            val (resume, favorite) = withContext(Dispatchers.IO) {
                c.userData.resumePoint(playlistId, ResumeKind.MOVIE, row.item.id) to (row.item.id in c.userData.favorites(playlistId, CatalogKind.MOVIE))
            }
            _ui.update { it.copy(resume = resume, favorite = favorite) }
            val details = try {
                c.vodDetails(playlistId, row.item.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _ui.update { it.copy(loading = false, details = details) }
        }
        viewModelScope.launch {
            c.resumeVersion.drop(1).collect {
                val playlistId = activeId() ?: return@collect
                val resume = withContext(Dispatchers.IO) { c.userData.resumePoint(playlistId, ResumeKind.MOVIE, row.item.id) }
                _ui.update { it.copy(resume = resume) }
            }
        }
    }

    fun toggleFavorite() {
        val playlistId = activeId() ?: return
        val favorite = !_ui.value.favorite
        _ui.update { it.copy(favorite = favorite) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.userData.setFavorite(playlistId, CatalogKind.MOVIE, row.item.id, favorite) }
            c.notifyFavoritesChanged()
        }
    }

    /** Lecture : reprise à la position enregistrée, sauf [fromStart] ou film terminé. Null si le mot de passe a disparu. */
    suspend fun nowPlaying(fromStart: Boolean): NowPlaying? = movieNowPlaying(c, row, fromStart)

    private fun activeId(): Long? = c.playlistsState.value?.firstOrNull { it.isActive }?.id
}
