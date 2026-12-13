package app.improvedtv.core.catalog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * Recherche « à la frappe » : attend une courte pause (debounce), annule la recherche précédente si une nouvelle
 * lettre arrive (mapLatest) et cherche hors du fil principal. Une requête vide vide les résultats sans chercher.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchController(
    scope: CoroutineScope,
    private val search: suspend (String) -> List<SearchHit>,
    debounceMs: Long = 200,
    private val searchDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val query = MutableStateFlow("")

    val results: StateFlow<List<SearchHit>> = query
        .map { it.trim() }
        .debounce(debounceMs)
        .distinctUntilChanged()
        .mapLatest { text -> if (text.isEmpty()) emptyList() else safeSearch(text) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Une erreur de recherche (SQLite…) donne une liste vide : elle ne doit ni planter l'app ni arrêter les recherches. */
    private suspend fun safeSearch(text: String): List<SearchHit> = try {
        withContext(searchDispatcher) { search(text) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    fun onQueryChanged(text: String) {
        query.value = text
    }
}
