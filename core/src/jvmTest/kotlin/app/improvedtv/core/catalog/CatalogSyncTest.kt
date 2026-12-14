package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageSettings
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
        assertFailsWith<CatalogSyncException> { sync.refresh(p, xtreamResponding(OK_CATALOG + ("get_vod_streams" to "<html/>"))) }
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

    /** Revue finale n° 1 : un échec du nettoyage APRÈS la bascule ne doit pas effacer le catalogue validé. */
    @Test
    fun pruneFailureKeepsNewCatalog() = runTest {
        sync.refresh(p, xtreamResponding(OK_CATALOG))
        t.driver.execute(
            null,
            """CREATE TRIGGER fail_prune BEFORE DELETE ON Category
               WHEN OLD.generation < (SELECT current_generation FROM CatalogState WHERE playlist_id = OLD.playlist_id AND kind = OLD.kind)
               BEGIN SELECT RAISE(ABORT, 'disk I/O error'); END""",
            0,
        )
        sync.refresh(p, xtreamResponding(OK_CATALOG + ("get_live_streams" to """[{"stream_id":12,"name":"FR| M6","category_id":"1"}]""")))
        assertEquals(listOf(12L), store.items(p, CatalogKind.LIVE, "1", 0, 10).map { it.id })
    }

    /** Revue finale n° 2 : deux rechargements simultanés ne doivent ni dupliquer ni tronquer le catalogue. */
    @Test
    fun concurrentRefreshesDoNotDuplicate() = runTest {
        coroutineScope {
            listOf(
                async { sync.refresh(p, xtreamResponding(OK_CATALOG, delayMs = 200)) },
                async { sync.refresh(p, xtreamResponding(OK_CATALOG, delayMs = 200)) },
            ).awaitAll()
        }
        assertEquals(2, store.items(p, CatalogKind.LIVE, "1", 0, 100).size + store.items(p, CatalogKind.LIVE, "2", 0, 100).size)
        assertEquals(2, t.count("SELECT COUNT(*) FROM CatalogItem WHERE kind = 'LIVE'"))
        assertEquals(t.count("SELECT COUNT(*) FROM CatalogItem"), t.count("SELECT COUNT(*) FROM CatalogSearch"))
    }

    /** Revue finale n° 3 : une liste vide (« [] ») ne doit pas remplacer un catalogue qui avait du contenu. */
    @Test
    fun emptyListKeepsPreviousCatalog() = runTest {
        sync.refresh(p, xtreamResponding(OK_CATALOG))
        assertFailsWith<CatalogSyncException> { sync.refresh(p, xtreamResponding(OK_CATALOG + ("get_live_streams" to "[]"))) }
        assertEquals(2, store.state(p, CatalogKind.LIVE)!!.itemCount)
        assertEquals(1, store.items(p, CatalogKind.LIVE, "1", 0, 10).size)
    }

    @Test
    fun emptyListAcceptedOnFirstSync() = runTest {
        sync.refresh(p, xtreamResponding(OK_CATALOG + ("get_series" to "[]")))
        assertEquals(0, store.state(p, CatalogKind.SERIES)!!.itemCount)
    }

    /** Phase 1c : l'échec d'une sorte n'empêche pas de recharger les suivantes ; l'erreur est relevée à la fin. */
    @Test
    fun failureOfOneKindDoesNotStopTheOthers() = runTest {
        sync.refresh(p, xtreamResponding(OK_CATALOG))
        val e = assertFailsWith<CatalogSyncException> {
            sync.refresh(
                p,
                xtreamResponding(
                    OK_CATALOG + ("get_vod_streams" to "<html/>") +
                        ("get_series" to """[{"series_id":31,"name":"Nouvelle","category_id":"4"}]"""),
                ),
            )
        }
        assertEquals(setOf(CatalogKind.LIVE, CatalogKind.SERIES), e.reports.map { it.kind }.toSet())
        assertEquals(setOf(CatalogKind.MOVIE), e.failures.keys)
        assertEquals(listOf(31L), store.items(p, CatalogKind.SERIES, "4", 0, 10).map { it.id }) // séries rechargées malgré l'échec des films
    }

    @Test
    fun progressEventsInOrder() = runTest {
        val events = mutableListOf<SyncProgress>()
        sync.refresh(p, xtreamResponding(OK_CATALOG), setOf(CatalogKind.LIVE, CatalogKind.MOVIE)) { events += it }
        assertEquals(
            listOf("Started LIVE", "Done LIVE", "Started MOVIE", "Done MOVIE"),
            events.map { e ->
                when (e) {
                    is SyncProgress.Started -> "Started ${e.kind}"
                    is SyncProgress.Done -> "Done ${e.report.kind}"
                    is SyncProgress.Failed -> "Failed ${e.kind}"
                }
            },
        )
    }
}
