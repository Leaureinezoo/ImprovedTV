package app.improvedtv.core.catalog

import app.improvedtv.core.language.CategoryVisibility
import app.improvedtv.core.language.LanguageDetector
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.language.Visibility

data class FilteredCategory(val category: CategoryView, val visibility: Visibility)

/** Filtre automatique des langues : catégories montrées, cachées ou « à trier », décisions de l'utilisateur. */
class CategoryFilter(private val store: CatalogStore, private val settings: LanguageSettings) {

    fun all(playlistId: Long, kind: CatalogKind): List<FilteredCategory> {
        val kept = settings.keptLanguages()
        return store.categories(playlistId, kind).map {
            FilteredCategory(it, CategoryVisibility.resolve(it.language, kept, it.userDecision))
        }
    }

    fun shown(playlistId: Long, kind: CatalogKind): List<CategoryView> = withVisibility(playlistId, kind, Visibility.SHOWN)

    fun toSort(playlistId: Long, kind: CatalogKind): List<CategoryView> = withVisibility(playlistId, kind, Visibility.TO_SORT)

    /** Section « Masquées » : autres langues et catégories cachées par l'utilisateur, pour rattraper une erreur. */
    fun hidden(playlistId: Long, kind: CatalogKind): List<CategoryView> = withVisibility(playlistId, kind, Visibility.HIDDEN)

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

    private fun withVisibility(playlistId: Long, kind: CatalogKind, visibility: Visibility) =
        all(playlistId, kind).filter { it.visibility == visibility }.map { it.category }
}
