package app.improvedtv.core.sync

import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.OK_CATALOG
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.epg.EPG_CATALOG
import app.improvedtv.core.epg.EVENING
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.EpgSync
import app.improvedtv.core.epg.H
import app.improvedtv.core.epg.NOW
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import java.util.Collections
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SyncCoordinatorTest {
    private val t = TestDatabase()
    private val settings = LanguageSettings(t.db)
    private val catalogStore = CatalogStore(t.db)
    private val epgStore = EpgStore(t.db)
    private val cacheDir = Path(SystemTemporaryDirectory, "sync-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private var clock = NOW
    private val playlists = PlaylistService(PlaylistRepository(t.db), InMemorySecretStore(), catalogStore, UserDataStore(t.db) { clock }, epgStore)
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var bodies: Map<String, Any> = EPG_CATALOG + ("xmltv" to EVENING) + OK_CATALOG.filterKeys { "vod" in it || "series" in it }
    private var delayMs = 0L
    private val p = playlists.add("P", XtreamServer("http://d.tld"), "moi", "secret")

    private val coordinator = SyncCoordinator(
        playlists,
        CatalogSync(catalogStore, settings) { clock },
        EpgSync(t.db, epgStore, settings, cacheDir, { clock }),
        catalogStore,
        epgStore,
        clientFor = { creds -> recordingClient(creds) },
        nowEpochSeconds = { clock },
    )

    private fun recordingClient(creds: app.improvedtv.core.xtream.XtreamCredentials) = XtreamClient(
        creds,
        HttpClient(
            MockEngine { request ->
                if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
                val key = if (request.url.encodedPath.endsWith("/xmltv.php")) "xmltv" else request.url.parameters["action"]!!
                requests += key
                when (val body = bodies[key]) {
                    is HttpStatusCode -> respond(ByteArray(0), body)
                    else -> respond((body ?: "[]").toString().encodeToByteArray(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            },
        ),
    )

    @AfterTest
    fun cleanup() {
        SystemFileSystem.list(cacheDir).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(cacheDir)
    }

    @Test
    fun ordersLiveGuideMoviesSeries() = runTest {
        coordinator.refreshAll(p)
        assertEquals(
            listOf("get_live_categories", "get_live_streams", "xmltv", "get_vod_categories", "get_vod_streams", "get_series_categories", "get_series"),
            requests.toList(),
        )
        assertEquals(SyncState.Idle, coordinator.state.value)
    }

    @Test
    fun liveReadyBeforeTheRest() = runTest {
        val seen = mutableListOf<SyncState>()
        backgroundScope.launch(Dispatchers.Unconfined) { coordinator.state.toList(seen) }
        coordinator.refreshAll(p)
        val live = seen.indexOfFirst { it is SyncState.Running && it.step == SyncStep.LIVE && !it.liveReady }
        val guide = seen.indexOfFirst { it is SyncState.Running && it.step == SyncStep.GUIDE && it.liveReady }
        assertTrue(live >= 0 && guide > live, "états vus : $seen")
    }

    @Test
    fun refreshIfNeededSkipsFreshData() = runTest {
        coordinator.refreshAll(p)
        requests.clear()
        clock = NOW + 1 * H
        coordinator.refreshIfNeeded(p)
        assertEquals(emptyList(), requests.toList())
    }

    @Test
    fun refreshIfNeededReloadsOnlyStaleParts() = runTest {
        coordinator.refreshAll(p)
        requests.clear()
        clock = NOW + 13 * H // catalogue périmé (12 h), guide encore frais (24 h)
        coordinator.refreshIfNeeded(p)
        assertFalse("xmltv" in requests)
        assertTrue("get_live_streams" in requests && "get_vod_streams" in requests && "get_series" in requests)
    }

    @Test
    fun deleteWaitsForRunningRefresh() = runTest {
        delayMs = 50
        val refresh = async(Dispatchers.Default) { coordinator.refreshAll(p) }
        coordinator.state.first { it is SyncState.Running }
        coordinator.deletePlaylist(p)
        refresh.await()
        for (table in listOf("CatalogState", "Category", "CatalogItem", "EpgState", "Programme")) {
            assertEquals(0, t.count("SELECT COUNT(*) FROM $table WHERE playlist_id = $p"), table)
        }
        assertTrue(PlaylistRepository(t.db).all().isEmpty())
    }

    @Test
    fun failureEndsInFailedWithRedactedReason() = runTest {
        bodies = bodies + ("get_vod_streams" to "<html/>")
        coordinator.refreshAll(p)
        val failed = assertIs<SyncState.Failed>(coordinator.state.value)
        assertFalse("secret" in failed.reason)
        assertTrue("get_series" in requests) // les séries sont rechargées malgré l'échec des films
    }

    /** Revue finale I5 : premier chargement — le direct seul d'abord, le reste seulement s'il a réussi. */
    @Test
    fun refreshRunsOnlyTheGivenSteps() = runTest {
        coordinator.refresh(p, setOf(SyncStep.LIVE))
        assertEquals(listOf("get_live_categories", "get_live_streams"), requests.toList())
    }

    // --- Révisions du 15/12 : chargements manuels bloquants, étapes cochées une à une.

    @Test
    fun stepsReportedOneByOne() = runTest {
        val seen = Collections.synchronizedList(mutableListOf<SyncState>())
        backgroundScope.launch(Dispatchers.Unconfined) { coordinator.state.toList(seen) }
        coordinator.refreshAll(p)
        val guide = seen.filterIsInstance<SyncState.Running>().first { it.step == SyncStep.GUIDE }
        assertEquals(StepStatus.DONE, guide.steps.getValue(SyncStep.LIVE).status)
        assertEquals(StepStatus.RUNNING, guide.steps.getValue(SyncStep.GUIDE).status)
        assertEquals(StepStatus.PENDING, guide.steps.getValue(SyncStep.SERIES).status)
    }

    @Test
    fun failureMarksTheStepAndOthersContinue() = runTest {
        bodies = bodies + ("get_vod_streams" to "<html/>")
        coordinator.refreshAll(p)
        val failed = assertIs<SyncState.Failed>(coordinator.state.value)
        assertEquals(setOf(SyncStep.MOVIES), failed.failedSteps)
        assertEquals(StepStatus.DONE, failed.steps.getValue(SyncStep.SERIES).status)
        assertFalse("secret" in failed.steps.getValue(SyncStep.MOVIES).reason.orEmpty())
    }

    /** Revue de conception : un fournisseur sans guide n'empêche pas d'ouvrir la playlist. */
    @Test
    fun missingGuideIsUnavailableNotFailure() = runTest {
        bodies = bodies + ("xmltv" to HttpStatusCode.NotFound)
        val seen = Collections.synchronizedList(mutableListOf<SyncState>())
        backgroundScope.launch(Dispatchers.Unconfined) { coordinator.state.toList(seen) }
        coordinator.refreshAll(p)
        assertEquals(SyncState.Idle, coordinator.state.value)
        val last = seen.filterIsInstance<SyncState.Running>().last()
        assertEquals(StepStatus.UNAVAILABLE, last.steps.getValue(SyncStep.GUIDE).status)
        assertTrue(epgStore.state(p) != null)
        assertTrue(coordinator.isComplete(p))
    }

    /** Relecture finale (I2) : direct en échec au premier chargement → le guide attend le direct (à réessayer). */
    @Test
    fun guideFailsWhenLiveIsMissing() = runTest {
        bodies = bodies + ("get_live_streams" to "<html/>")
        coordinator.refreshAll(p)
        val failed = assertIs<SyncState.Failed>(coordinator.state.value)
        assertEquals(setOf(SyncStep.LIVE, SyncStep.GUIDE), failed.failedSteps)
        assertEquals(null, epgStore.state(p)) // rien d'enregistré : « Réessayer » le refera
        bodies = bodies - "get_live_streams" + ("get_live_streams" to EPG_CATALOG.getValue("get_live_streams"))
        coordinator.refresh(p, failed.failedSteps)
        assertEquals(SyncState.Idle, coordinator.state.value)
        assertTrue(epgStore.state(p)!!.programmeCount > 0)
    }

    @Test
    fun noGuideChannelIsUnavailable() = runTest {
        bodies = bodies + ("get_live_streams" to """[{"stream_id":10,"name":"FR| TF1","category_id":"1"}]""")
        coordinator.refreshAll(p)
        assertEquals(SyncState.Idle, coordinator.state.value)
        assertTrue(epgStore.state(p) != null)
        assertTrue(coordinator.isComplete(p))
    }

    @Test
    fun completeOnlyWhenEveryStepSucceededOnce() = runTest {
        coordinator.refresh(p, setOf(SyncStep.LIVE))
        assertFalse(coordinator.isComplete(p))
        assertEquals(null, coordinator.lastLoadedAt(p))
        coordinator.refresh(p, setOf(SyncStep.GUIDE, SyncStep.MOVIES))
        clock = NOW + 1 * H
        coordinator.refresh(p, setOf(SyncStep.SERIES))
        assertTrue(coordinator.isComplete(p))
        assertEquals(NOW, coordinator.lastLoadedAt(p)) // la partie la plus ancienne
    }
}
