package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.xtream.XtreamException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CatalogSyncTest {
    private val t = TestDatabase()
    private val store = CatalogStore(t.db)
    private val now = 1_765_000_000L
    private val sync = CatalogSync(store, LanguageSettings(t.db)) { now }
    private val p = 1L

    @Test
    fun refreshFillsAllKinds() = runTest {
        val reports = sync.refresh(p, xtreamResponding(OK_CATALOG))
        assertEquals(setOf(CatalogKind.LIVE, CatalogKind.MOVIE, CatalogKind.SERIES), reports.map { it.kind }.toSet())
        assertEquals("fr", store.categories(p, CatalogKind.LIVE).first { it.name == "FR | Généraliste" }.language)
        assertEquals("de", store.categories(p, CatalogKind.LIVE).first { it.name == "DE | Sport" }.language)
        assertEquals(77338L, store.items(p, CatalogKind.MOVIE, "3", 0, 10).single { it.id == 21L }.tmdbId)
        assertEquals(listOf(30L), store.items(p, CatalogKind.SERIES, "4", 0, 10).map { it.id })
    }

    @Test
    fun failedRefreshKeepsPreviousCatalog() = runTest {
        sync.refresh(p, xtreamResponding(OK_CATALOG))
        assertFailsWith<XtreamException> { sync.refresh(p, xtreamResponding(OK_CATALOG + ("get_vod_streams" to "<html/>"))) }
        assertEquals(2, store.state(p, CatalogKind.MOVIE)!!.itemCount)
        assertEquals(2, store.items(p, CatalogKind.MOVIE, "3", 0, 10).size)
        assertEquals(0, t.count("SELECT COUNT(*) FROM CatalogItem WHERE kind = 'MOVIE' AND generation = 2"))
    }

    @Test
    fun syncedAtRecorded() = runTest {
        sync.refresh(p, xtreamResponding(OK_CATALOG))
        assertEquals(now, store.state(p, CatalogKind.LIVE)!!.syncedAtEpochSeconds)
    }

    @Test
    fun secondRefreshReplacesContent() = runTest {
        sync.refresh(p, xtreamResponding(OK_CATALOG))
        sync.refresh(p, xtreamResponding(OK_CATALOG + ("get_live_streams" to """[{"stream_id":12,"name":"FR| M6","category_id":"1"}]""")))
        assertEquals(listOf(12L), store.items(p, CatalogKind.LIVE, "1", 0, 10).map { it.id })
        assertEquals(1, t.count("SELECT COUNT(*) FROM CatalogItem WHERE kind = 'LIVE'"))
    }
}
