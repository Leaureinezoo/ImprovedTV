package app.improvedtv.core.db

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CategoryRow
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.catalog.TestDatabase
import kotlin.test.Test
import kotlin.test.assertEquals

class EpgSchemaTest {
    private val t = TestDatabase()
    private val store = CatalogStore(t.db)

    private fun channel(id: Long, category: String, epg: String?) =
        ItemRow(id, "Chaîne $id", category, null, epg, false, null, null, null, id.toInt())

    @Test
    fun shownEpgChannelIdsOnlyFromShownCategories() {
        val g = store.beginGeneration(1, CatalogKind.LIVE)
        store.insertCategories(1, CatalogKind.LIVE, g, listOf(CategoryRow("fr", "FR | Infos", 0, "fr"), CategoryRow("de", "DE | Sport", 1, "de")))
        store.insertItems(1, CatalogKind.LIVE, g, listOf(channel(1, "fr", "tf1.fr"), channel(2, "de", "zdf.de"), channel(3, "fr", null), channel(4, "fr", "  "), channel(5, "fr", "tf1.fr")))
        store.commitGeneration(1, CatalogKind.LIVE, g, 1, 5)
        val ids = t.db.catalogQueries.shownEpgChannelIds(1, listOf("fr", "en"), 0L).executeAsList()
        assertEquals(listOf("tf1.fr"), ids)
    }

    @Test
    fun programmeTableExists() {
        assertEquals(0, t.count("SELECT COUNT(*) FROM Programme"))
        assertEquals(0, t.count("SELECT COUNT(*) FROM EpgState"))
    }
}
