package app.improvedtv.core.catalog

import app.improvedtv.core.language.CategoryVisibility
import app.improvedtv.core.language.LanguageDetector
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.language.Visibility
import app.improvedtv.core.language.VisibilitySource

data class FilteredCategory(val category: CategoryView, val visibility: Visibility, val source: VisibilitySource)

/** Filtre des langues (révision du 15/12) : montrées ou cachées, automatiquement (langues) ou manuellement (choix). */
class CategoryFilter(private val store: CatalogStore, private val settings: LanguageSettings) {

    fun all(playlistId: Long, kind: CatalogKind): List<FilteredCategory> {
        val kept = settings.keptLanguages()
        val noLanguageShown = settings.noLanguageShown()
        return store.categories(playlistId, kind).map {
            FilteredCategory(
                it,
                CategoryVisibility.resolve(it.language, kept, noLanguageShown, it.userDecision),
                CategoryVisibility.source(it.userDecision),
            )
        }
    }

    fun shown(playlistId: Long, kind: CatalogKind): List<CategoryView> =
        all(playlistId, kind).filter { it.visibility == Visibility.SHOWN }.map { it.category }

    /** Toutes les cachées (automatiquement ou manuellement). */
    fun hidden(playlistId: Long, kind: CatalogKind): List<CategoryView> =
        all(playlistId, kind).filter { it.visibility == Visibility.HIDDEN }.map { it.category }

    /** Une des quatre listes de l'écran Langues. */
    fun list(playlistId: Long, kind: CatalogKind, visibility: Visibility, source: VisibilitySource): List<CategoryView> =
        all(playlistId, kind).filter { it.visibility == visibility && it.source == source }.map { it.category }

    /** Nombre de catégories de chacune des quatre listes, toutes sortes confondues (direct, films, séries). */
    fun counts(playlistId: Long): Map<Pair<Visibility, VisibilitySource>, Int> =
        CatalogKind.entries.flatMap { all(playlistId, it) }.groupingBy { it.visibility to it.source }.eachCount()

    /** true = montrer, false = cacher, null = revenir à la règle automatique. */
    fun decide(playlistId: Long, kind: CatalogKind, categoryId: String, visible: Boolean?) =
        store.setDecision(playlistId, kind, categoryId, visible)

    /** « Tout remettre en automatique » : efface les choix Montrer / Cacher de la playlist. */
    fun resetDecisions(playlistId: Long) = store.resetDecisions(playlistId)

    /** Après une modification des règles : recalcule la langue de toutes les catégories de la playlist. */
    fun reclassify(playlistId: Long) {
        val rules = settings.rules()
        for (kind in CatalogKind.entries) {
            store.updateCategoryLanguages(playlistId, kind) { name -> LanguageDetector.detect(name, rules) }
        }
    }
}
