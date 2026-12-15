package app.improvedtv

import app.improvedtv.core.catalog.CatalogKind
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

/** Retour du Pixel (15/12) : les États-Unis deviennent une langue à part ; au lancement suivant, les catégories déjà là sont reclassées. */
class LanguageUpgradeTest {
    @get:Rule val main = MainDispatcherRule()
    private val catalog = LIVE_CATALOG + ("xmltv" to GUIDE) +
        ("get_live_categories" to """[{"category_id":"1","category_name":"FR | Généraliste"},{"category_id":"5","category_name":"US | Entertainment"}]""")
    private val app = TestApp(catalog)
    private val c = app.container

    private fun languageOf(p: Long, name: String) = c.filter.shown(p, CatalogKind.LIVE).firstOrNull { it.name == name }?.language

    @Test
    fun startupReclassifiesCategoriesAfterRulesUpgrade() = runTest {
        val p = app.loadedPlaylist()
        assertEquals("us", languageOf(p, "US | Entertainment"))
        // État laissé par une version précédente : la catégorie était classée en anglais, recalcul demandé.
        c.catalogStore.updateCategoryLanguages(p, CatalogKind.LIVE) { name -> if (name.startsWith("US")) "en" else "fr" }
        c.db.languageQueries.putSetting("language.reclassify", "1")
        assertEquals("en", languageOf(p, "US | Entertainment"))
        c.startup().join()
        assertEquals("us", languageOf(p, "US | Entertainment"))
    }
}
