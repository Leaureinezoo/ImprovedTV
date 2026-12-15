package app.improvedtv.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.core.catalog.DisplayNames
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.catalog.SearchController
import app.improvedtv.core.catalog.SearchHit
import app.improvedtv.core.userdata.ResumeKind
import app.improvedtv.feature.vod.PosterRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** Un résultat : le nom nettoyé (« TF1 » + badge), l'image (logo ou affiche) et la ligne du catalogue pour l'ouvrir. */
data class SearchItem(val hit: SearchHit, val name: DisplayName, val imageUrl: String?, val item: ItemRow)

/** [searching] : la saisie n'a pas encore ses résultats (pause de frappe ou recherche en cours). */
data class SearchUi(
    val query: String,
    val channels: List<SearchItem>,
    val movies: List<SearchItem>,
    val series: List<SearchItem>,
    val searching: Boolean,
) {
    /** « Aucun résultat » : une recherche terminée, non vide, sans rien dans les trois sections. */
    val noResults: Boolean get() = !searching && query.isNotBlank() && channels.isEmpty() && movies.isEmpty() && series.isEmpty()
}

/**
 * Recherche regroupée (spec 1c) : chaînes, films, séries des catégories montrées, à la frappe ([SearchController] :
 * pause de frappe, recherche précédente annulée, hors du fil principal).
 */
class SearchViewModel(private val c: AppContainer) : ViewModel() {

    private data class Outcome(val query: String, val channels: List<SearchItem>, val movies: List<SearchItem>, val series: List<SearchItem>)

    private val query = MutableStateFlow("")
    private val controller = SearchController(viewModelScope, ::outcome, empty = Outcome("", emptyList(), emptyList(), emptyList()), debounceMs = DEBOUNCE_MS, searchDispatcher = Dispatchers.IO)

    val ui: StateFlow<SearchUi> = combine(query, controller.results) { text, found ->
        SearchUi(text, found.channels, found.movies, found.series, searching = text.trim() != found.query)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SearchUi("", emptyList(), emptyList(), emptyList(), searching = false))

    fun onQuery(text: String) {
        query.value = text
        controller.onQueryChanged(text)
    }

    /** Film ou série à ouvrir, avec sa reprise (pour « Reprendre à … / Depuis le début »). */
    suspend fun posterRow(item: SearchItem): PosterRow = withContext(Dispatchers.IO) {
        val playlistId = activePlaylistId()
        val resume = if (playlistId != null && item.hit.kind == CatalogKind.MOVIE) c.userData.resumePoint(playlistId, ResumeKind.MOVIE, item.item.id) else null
        PosterRow(item.item, item.name, resume)
    }

    private fun activePlaylistId(): Long? = c.playlistsState.value?.firstOrNull { it.isActive }?.id

    /** Une erreur donne une recherche terminée sans résultat (l'indicateur « recherche… » ne reste pas affiché). */
    private suspend fun outcome(text: String): Outcome = try {
        val playlistId = activePlaylistId() ?: return Outcome(text, emptyList(), emptyList(), emptyList())
        val grouped = c.catalogSearch.searchGrouped(playlistId, text, PER_KIND)
        val rules = c.languages.rules()
        fun items(kind: CatalogKind, hits: List<SearchHit>): List<SearchItem> {
            val rows = c.catalogStore.itemsByIds(playlistId, kind, hits.map { it.itemId }).associateBy { it.id }
            return hits.mapNotNull { hit -> rows[hit.itemId]?.let { SearchItem(hit, DisplayNames.clean(hit.name, rules), it.imageUrl, it) } }
        }
        Outcome(text, items(CatalogKind.LIVE, grouped.channels), items(CatalogKind.MOVIE, grouped.movies), items(CatalogKind.SERIES, grouped.series))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome(text, emptyList(), emptyList(), emptyList())
    }

    private companion object {
        const val DEBOUNCE_MS = 250L
        const val PER_KIND = 30
    }
}
