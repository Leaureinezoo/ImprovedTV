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
 * lettre arrive (mapLatest) et cherche hors du fil principal. Une requête vide donne [empty] sans chercher.
 * [T] : liste de résultats, ou résultats regroupés (écran de recherche).
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchController<T>(
    scope: CoroutineScope,
    private val search: suspend (String) -> T,
    private val empty: T,
    debounceMs: Long = 200,
    private val searchDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val query = MutableStateFlow("")

    val results: StateFlow<T> = query
        .map { it.trim() }
        .debounce(debounceMs)
        .distinctUntilChanged()
        .mapLatest { text -> if (text.isEmpty()) empty else safeSearch(text) }
        .stateIn(scope, SharingStarted.Eagerly, empty)

    /** Une erreur de recherche (SQLite…) donne [empty] : elle ne doit ni planter l'app ni arrêter les recherches. */
    private suspend fun safeSearch(text: String): T = try {
        withContext(searchDispatcher) { search(text) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        empty
    }

    fun onQueryChanged(text: String) {
        query.value = text
    }
}
