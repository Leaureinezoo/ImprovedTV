package app.improvedtv.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CategoryView
import app.improvedtv.core.catalog.FilteredCategory
import app.improvedtv.core.language.CategoryVisibility
import app.improvedtv.core.language.Language
import app.improvedtv.core.language.Visibility
import app.improvedtv.core.language.VisibilitySource
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.text.TextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ordre alphabétique français (« États-Unis » avant « Français »). */
private val FRENCH: Comparator<String> = java.text.Collator.getInstance(java.util.Locale.FRENCH).let { c -> Comparator { a, b -> c.compare(a, b) } }

/** Les quatre listes de l'écran Langues (révision du 15/12). */
enum class CategoryList(val visibility: Visibility, val source: VisibilitySource, val title: String) {
    AUTO_SHOWN(Visibility.SHOWN, VisibilitySource.AUTO, "Montrées automatiquement"),
    AUTO_HIDDEN(Visibility.HIDDEN, VisibilitySource.AUTO, "Cachées automatiquement"),
    MANUAL_SHOWN(Visibility.SHOWN, VisibilitySource.MANUAL, "Montrées manuellement"),
    MANUAL_HIDDEN(Visibility.HIDDEN, VisibilitySource.MANUAL, "Cachées manuellement"),
}

/**
 * Catégorie d'une sorte donnée (direct, films, séries) : sa visibilité, d'où elle vient, et [automatic] celle que
 * donneraient les langues seules (« serait montrée / cachée » dans une liste manuelle).
 */
data class CategoryEntry(
    val kind: CatalogKind,
    val view: CategoryView,
    val visibility: Visibility = Visibility.SHOWN,
    val source: VisibilitySource = VisibilitySource.AUTO,
    val automatic: Visibility = visibility,
)

/** Écran principal : langues sélectionnées (libellés), réglage « sans langue », nombre de catégories de chaque liste. */
data class LanguagesSummary(
    val keptLabels: List<String> = emptyList(),
    val noLanguageShown: Boolean = false,
    val counts: Map<CategoryList, Int> = emptyMap(),
)

/**
 * Réglages > Langues (révision du 15/12) : les langues décident (automatiquement), l'utilisateur peut corriger une
 * catégorie (manuellement). En quittant l'écran, si le direct a changé, le guide est rechargé (bloquant) ; le guide
 * des autres playlists est marqué périmé quand les langues ont changé.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LanguagesViewModel(private val c: AppContainer) : ViewModel() {
    private data class Data(
        val playlistId: Long?,
        val kept: Set<String>,
        val available: List<Language>,
        val noLanguageShown: Boolean,
        val categories: Map<CatalogKind, List<FilteredCategory>>,
    ) {
        val liveShown: Set<String>
            get() = categories[CatalogKind.LIVE].orEmpty().filter { it.visibility == Visibility.SHOWN }.map { it.category.id }.toSet()
    }

    // Relu à chaque changement (langues, choix) et à chaque étape d'un rechargement (l'écran peut rester ouvert).
    private val data: StateFlow<Data?> = combine(
        c.playlistsState.map { list -> list?.firstOrNull { it.isActive }?.id },
        c.catalogVersion,
        c.sync.state,
    ) { id, _, _ -> id }
        .mapLatest { id -> withContext(Dispatchers.IO) { load(id) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** État à l'ouverture de l'écran, pour savoir en le quittant si le guide doit être rechargé. */
    private var opened: Data? = null

    init {
        viewModelScope.launch { opened = data.filterNotNull().first() }
    }

    val summary: StateFlow<LanguagesSummary> = data.map { d ->
        if (d == null) return@map LanguagesSummary()
        val labels = d.available.filter { it.code in d.kept }.map { it.label }.sortedWith(FRENCH)
        val counts = CategoryList.entries.associateWith { list ->
            d.categories.values.sumOf { all -> all.count { it.visibility == list.visibility && it.source == list.source } }
        }
        LanguagesSummary(labels, d.noLanguageShown, counts)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LanguagesSummary())

    val kept: StateFlow<Set<String>> = data.map { it?.kept.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Langues proposées : les sélectionnées d'abord, puis par ordre alphabétique. */
    val available: StateFlow<List<Language>> = data.map { d ->
        d?.available.orEmpty().sortedWith(compareBy<Language> { it.code !in d?.kept.orEmpty() }.thenBy(FRENCH) { it.label })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Une des quatre listes pour une sorte, filtrée par [query] (sans accents ni majuscules). */
    fun categories(list: CategoryList, kind: CatalogKind, query: String): Flow<List<CategoryEntry>> {
        val needle = TextNormalizer.normalize(query)
        return data.filterNotNull().map { d ->
            d.categories[kind].orEmpty()
                .filter { it.visibility == list.visibility && it.source == list.source }
                .filter { needle.isEmpty() || needle in TextNormalizer.normalize(it.category.name) }
                .map { f ->
                    val automatic = CategoryVisibility.resolve(f.category.language, d.kept, d.noLanguageShown, null)
                    CategoryEntry(kind, f.category, f.visibility, f.source, automatic)
                }
        }
    }

    /** Liste automatique : la catégorie prend la visibilité contraire et passe dans la liste « manuellement ». */
    fun toggle(entry: CategoryEntry) = decide(entry, entry.visibility != Visibility.SHOWN)

    /** Libellé d'une langue (« Français ») ou d'un pays reconnu (« Afghanistan ») ; null : sans langue. */
    fun languageLabel(code: String?): String? = code?.let { LanguageLabels.label(it, data.value?.available.orEmpty()) }

    /** Liste manuelle : la catégorie revient à l'automatique. */
    fun cancel(entry: CategoryEntry) = decide(entry, null)

    fun setKept(codes: Set<String>) = change { c.languages.setKeptLanguages(codes) }

    fun setAllKept(all: Boolean) = change { c.languages.setAllKept(all) }

    fun setNoLanguageShown(shown: Boolean) = change { c.languages.setNoLanguageShown(shown) }

    fun clearManualChoices() {
        val id = activeId() ?: return
        change { c.filter.resetDecisions(id) }
    }

    fun resetToDefaults() = change { c.languages.resetToDefaults() }

    /**
     * En quittant l'écran : si les chaînes montrées du direct ont changé, chargement bloquant du guide (il ne garde que
     * les chaînes montrées) ; si les langues ont changé, guide des autres playlists périmé. Null : rien à faire.
     */
    fun onLeave(): Job? {
        val now = data.value ?: return null
        val before = opened ?: return null
        val liveChanged = now.liveShown != before.liveShown
        val languagesChanged = now.kept != before.kept || now.noLanguageShown != before.noLanguageShown
        if (!liveChanged && !languagesChanged) return null
        opened = now
        return c.appScope.launch {
            if (languagesChanged) {
                withContext(Dispatchers.IO) {
                    c.playlistRepo.all().filter { it.id != now.playlistId }.forEach { c.epgStore.markStale(it.id) }
                }
            }
            if (liveChanged) now.playlistId?.let { c.startManualLoad(it, setOf(SyncStep.GUIDE))?.join() }
        }
    }

    private fun decide(entry: CategoryEntry, visible: Boolean?) {
        val id = activeId() ?: return
        change { c.filter.decide(id, entry.kind, entry.view.id, visible) }
    }

    private fun change(block: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { block() }
            c.notifyCatalogChanged()
        }
    }

    private fun activeId(): Long? = c.playlistsState.value?.firstOrNull { it.isActive }?.id

    private fun load(playlistId: Long?): Data {
        val kept = c.languages.keptLanguages()
        val available = c.languages.rules().languages
        val categories = if (playlistId == null) emptyMap() else CatalogKind.entries.associateWith { c.filter.all(playlistId, it) }
        return Data(playlistId, kept, available, c.languages.noLanguageShown(), categories)
    }
}
