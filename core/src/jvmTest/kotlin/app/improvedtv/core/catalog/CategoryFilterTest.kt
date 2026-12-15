package app.improvedtv.core.catalog

import app.improvedtv.core.language.VisibilitySource
import app.improvedtv.core.language.Visibility
import app.improvedtv.core.language.LanguageDetector
import app.improvedtv.core.language.LanguageSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CategoryFilterTest {
    private val t = TestDatabase()
    private val store = CatalogStore(t.db)
    private val settings = LanguageSettings(t.db)
    private val filter = CategoryFilter(store, settings)
    private val p = 1L
    private val live = CatalogKind.LIVE

    init {
        val names = listOf("fr" to "FR | Infos", "de" to "DE | Sport", "4k" to "4K UHD")
        val g = store.beginGeneration(p, live)
        store.insertCategories(p, live, g, names.mapIndexed { i, (id, name) -> CategoryRow(id, name, i, LanguageDetector.detect(name, settings.rules())) })
        store.commitGeneration(p, live, g, 1_000, 0)
    }

    private fun shownNames() = filter.shown(p, live).map { it.name }

    @Test
    fun shownExcludesOtherLanguagesAndUnknown() {
        assertEquals(listOf("FR | Infos"), shownNames())
        // Sans langue : suit le réglage, cachée par défaut (révision du 15/12).
        assertEquals(listOf("DE | Sport", "4K UHD"), filter.list(p, live, Visibility.HIDDEN, VisibilitySource.AUTO).map { it.name })
    }

    @Test
    fun userDecisionMovesCategory() {
        filter.decide(p, live, "4k", true)
        assertTrue("4K UHD" in shownNames())
        assertEquals(listOf("4K UHD"), filter.list(p, live, Visibility.SHOWN, VisibilitySource.MANUAL).map { it.name })
    }

    @Test
    fun keepingGermanShowsIt() {
        settings.setKeptLanguages(setOf("fr", "en", "de"))
        assertTrue("DE | Sport" in shownNames())
    }

    @Test
    fun newAliasReclassifies() {
        settings.addAlias("fr", "uhd")
        filter.reclassify(p)
        assertTrue("4K UHD" in shownNames())
    }

    /** Phase 1c, section « Masquées » : autres langues et catégories cachées par l'utilisateur, pour rattraper une erreur. */
    @Test
    fun hiddenListsLanguageHiddenAndUserHidden() {
        assertEquals(listOf("DE | Sport", "4K UHD"), filter.hidden(p, live).map { it.name })
        filter.decide(p, live, "fr", false)
        assertEquals(listOf("FR | Infos", "DE | Sport", "4K UHD"), filter.hidden(p, live).map { it.name })
    }

    /** Retour du Pixel (15/12) : un bouton remet tous les choix « Montrer / Cacher » en automatique. */
    @Test
    fun resetDecisionsReturnsToAutomatic() {
        filter.decide(p, live, "4k", true)
        filter.decide(p, live, "fr", false)
        assertEquals(listOf("4K UHD"), shownNames())
        filter.resetDecisions(p)
        assertEquals(listOf("FR | Infos"), shownNames())
        // Sans langue : suit le réglage, cachée par défaut (révision du 15/12).
        assertEquals(listOf("DE | Sport", "4K UHD"), filter.list(p, live, Visibility.HIDDEN, VisibilitySource.AUTO).map { it.name })
    }
}
