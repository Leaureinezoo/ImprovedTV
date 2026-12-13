package app.improvedtv.core.catalog

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.language.LanguageSettings
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Revue finale n° 5 : exécute réellement le schéma FTS4 et la recherche avec le SQLite d'Apple (simulateurs iOS/tvOS). */
class AppleSqliteFtsTest {
    @Test
    fun ftsSearchWorksWithAppleSqlite() {
        val driver = NativeSqliteDriver(
            ImprovedTVDatabase.Schema,
            "fts-test-${Random.nextLong()}.db",
            onConfiguration = { it.copy(inMemory = true) },
        )
        val db = ImprovedTVDatabase(driver)
        val store = CatalogStore(db)
        val settings = LanguageSettings(db)
        val g = store.beginGeneration(1, CatalogKind.LIVE)
        store.insertCategories(1, CatalogKind.LIVE, g, listOf(CategoryRow("c", "FR | Généraliste", 0, "fr")))
        store.insertItems(1, CatalogKind.LIVE, g, listOf(ItemRow(1, "FR| TF1 FHD", "c", null, null, false, null, null, null, 0)))
        store.commitGeneration(1, CatalogKind.LIVE, g, 1, 1)
        assertEquals(listOf("FR| TF1 FHD"), CatalogSearch(db, settings).search(1, "tf", setOf(CatalogKind.LIVE)).map { it.name })
        store.pruneOldGenerations(1, CatalogKind.LIVE)
        store.deletePlaylistData(1)
        driver.close()
    }
}
