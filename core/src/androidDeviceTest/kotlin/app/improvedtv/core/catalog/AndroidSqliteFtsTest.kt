package app.improvedtv.core.catalog

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.language.LanguageSettings
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** Vérifie, avec le SQLite du système Android (pas celui de la JVM de test), l'index FTS4 et la recherche. */
@RunWith(AndroidJUnit4::class)
class AndroidSqliteFtsTest {
    @Test
    fun ftsSearchWorksWithDeviceSqlite() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = ImprovedTVDatabase(AndroidSqliteDriver(ImprovedTVDatabase.Schema, context, null))
        val store = CatalogStore(db)
        val settings = LanguageSettings(db)
        val g = store.beginGeneration(1, CatalogKind.LIVE)
        store.insertCategories(1, CatalogKind.LIVE, g, listOf(CategoryRow("c", "FR | Généraliste", 0, "fr")))
        store.insertItems(1, CatalogKind.LIVE, g, listOf(ItemRow(1, "FR| TF1 FHD", "c", null, null, false, null, null, null, 0)))
        store.commitGeneration(1, CatalogKind.LIVE, g, 1, 1)
        assertEquals(listOf("FR| TF1 FHD"), CatalogSearch(db, settings).search(1, "tf", setOf(CatalogKind.LIVE)).map { it.name })
    }
}
