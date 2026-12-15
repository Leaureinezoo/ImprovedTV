package app.improvedtv.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CategoryView
import app.improvedtv.core.language.VisibilitySource
import app.improvedtv.core.language.Language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Catégorie d'une sorte donnée (direct, films, séries), pour les listes « À trier » et « Masquées ». */
data class CategoryEntry(val kind: CatalogKind, val view: CategoryView)

/**
 * Réglages > Langues : langues gardées, « À trier » (Montrer / Cacher) et « Masquées » (pour rattraper une catégorie
 * cachée à tort, comme « AL PACINO » pris pour de l'albanais). Pas d'édition des règles en 1c (spec).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LanguagesViewModel(private val c: AppContainer) : ViewModel() {
    private data class Data(
        val kept: Set<String> = emptySet(),
        val available: List<Language> = emptyList(),
        val toSort: List<CategoryEntry> = emptyList(),
        val hidden: List<CategoryEntry> = emptyList(),
    )

    // Aussi à chaque étape d'un rechargement : l'écran ouvert pendant l'arrivée des films et séries se met à jour.
    private val data: StateFlow<Data> = combine(
        c.playlistsState.map { list -> list?.firstOrNull { it.isActive }?.id },
        c.catalogVersion,
        c.sync.state,
    ) { id, _, _ -> id }
        .mapLatest { id -> withContext(Dispatchers.IO) { load(id) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Data())

    val kept: StateFlow<Set<String>> = data.map { it.kept }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val available: StateFlow<List<Language>> = data.map { it.available }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val toSort: StateFlow<List<CategoryEntry>> = data.map { it.toSort }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val hidden: StateFlow<List<CategoryEntry>> = data.map { it.hidden }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Le guide ne garde que les chaînes montrées : il est rechargé après un changement de langues (spec 1c). */
    fun setKept(codes: Set<String>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.languages.setKeptLanguages(codes) }
            c.notifyCatalogChanged()
            activeId()?.let { id -> c.appScope.launch { c.sync.refreshGuide(id) } }
        }
    }

    fun show(kind: CatalogKind, categoryId: String) = decide(kind, categoryId, true)
    fun hide(kind: CatalogKind, categoryId: String) = decide(kind, categoryId, false)

    /** « Tout remettre en automatique » : efface tous les choix Montrer / Cacher de la playlist active. */
    fun resetAll() {
        val id = activeId() ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.filter.resetDecisions(id) }
            c.notifyCatalogChanged()
        }
    }

    /** Retour à la règle automatique (langue détectée). */
    fun reset(kind: CatalogKind, categoryId: String) = decide(kind, categoryId, null)

    private fun decide(kind: CatalogKind, categoryId: String, visible: Boolean?) {
        val id = activeId() ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.filter.decide(id, kind, categoryId, visible) }
            c.notifyCatalogChanged()
        }
    }

    private fun activeId(): Long? = c.playlistsState.value?.firstOrNull { it.isActive }?.id

    private fun load(playlistId: Long?): Data {
        val kept = c.languages.keptLanguages()
        val available = c.languages.rules().languages.sortedBy { it.label }
        if (playlistId == null) return Data(kept, available)
        val toSort = CatalogKind.entries.flatMap { kind ->
            c.filter.all(playlistId, kind).filter { it.source == VisibilitySource.AUTO && it.category.language == null }.map { CategoryEntry(kind, it.category) }
        }
        val hidden = CatalogKind.entries.flatMap { kind -> c.filter.hidden(playlistId, kind).map { CategoryEntry(kind, it) } }
        return Data(kept, available, toSort, hidden)
    }
}
