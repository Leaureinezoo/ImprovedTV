package app.improvedtv.core.session

import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.CategoryFilter
import app.improvedtv.core.catalog.OK_CATALOG
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.epg.EPG_CATALOG
import app.improvedtv.core.epg.EVENING
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.EpgSync
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.sync.StepStatus
import app.improvedtv.core.sync.SyncCoordinator
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import java.util.Collections
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import app.improvedtv.core.session.EditResult
import app.improvedtv.core.session.PlaylistEdit
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Étape 1 Apple TV, tâche 3 : la session des playlists (chargements manuels bloquants, activation, suppression) vit dans
 * le cœur, partagée par Android et Apple TV. Mêmes règles que les révisions du 15/12 et la relecture finale.
 */
class PlaylistSessionTest {
    private val t = TestDatabase()
    private val now = 1_800_000_000L
    private val settings = LanguageSettings(t.db)
    private val catalogStore = CatalogStore(t.db)
    private val epgStore = EpgStore(t.db)
    private val cacheDir = Path(SystemTemporaryDirectory, "session-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val repo = PlaylistRepository(t.db) { now }
    private val playlists = PlaylistService(repo, InMemorySecretStore(), catalogStore, UserDataStore(t.db) { now }, epgStore)
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile private var bodies: Map<String, Any> = EPG_CATALOG + ("xmltv" to EVENING) + OK_CATALOG.filterKeys { "vod" in it || "series" in it }

    private val sync = SyncCoordinator(
        playlists,
        CatalogSync(catalogStore, settings) { now },
        EpgSync(t.db, epgStore, settings, cacheDir, { now }),
        catalogStore,
        epgStore,
        clientFor = { creds ->
            XtreamClient(creds, HttpClient(MockEngine { request ->
                val key = if (request.url.encodedPath.endsWith("/xmltv.php")) "xmltv" else request.url.parameters["action"] ?: "auth"
                requests += key
                respond((bodies[key] ?: "[]").toString().encodeToByteArray(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }))
        },
        nowEpochSeconds = { now },
    )
    private val session = PlaylistSession(
        db = t.db, cacheDir = cacheDir, sync = sync, playlistRepo = repo, playlists = playlists,
        catalogStore = catalogStore, epgStore = epgStore, languages = settings, filter = CategoryFilter(catalogStore, settings),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO), onCatalogChanged = {},
    )
    private val a = playlists.add("A", XtreamServer("http://a.tld"), "moi", "secret") // première : active
    private val b = playlists.add("B", XtreamServer("http://b.tld"), "moi", "secret")

    @Test
    fun manualLoadBlocksUntilAllStepsDone() = runTest {
        val job = assertNotNull(session.startManualLoad(a))
        assertNotNull(session.manualLoad.value)
        job.join()
        assertNull(session.manualLoad.value)
        assertTrue(sync.isComplete(a))
    }

    @Test
    fun failedStepStaysAndRetryRerunsOnlyIt() = runTest {
        val good = bodies.getValue("get_vod_streams")
        bodies = bodies + ("get_vod_streams" to "<html/>")
        session.startManualLoad(a)!!.join()
        val load = assertNotNull(session.manualLoad.value)
        assertEquals(setOf(SyncStep.MOVIES), load.failedSteps)
        assertEquals(StepStatus.DONE, load.progress.getValue(SyncStep.SERIES).status)
        bodies = bodies + ("get_vod_streams" to good)
        requests.clear()
        session.retryManualLoad()!!.join()
        assertNull(session.manualLoad.value)
        assertTrue("get_vod_streams" in requests && "get_live_streams" !in requests, "$requests")
    }

    @Test
    fun incompletePlaylistBecomesActiveOnlyWhenLoaded() = runTest {
        session.startManualLoad(a)!!.join()
        bodies = bodies + ("get_series" to "<html/>")
        session.openPlaylist(b).join()
        repeat(500) { if (session.manualLoad.value?.failure != null) return@repeat; Thread.sleep(10) }
        assertEquals(a, repo.active()?.id) // en échec : la précédente reste active
        bodies = bodies - "get_series" + ("get_series" to OK_CATALOG.getValue("get_series"))
        session.retryManualLoad()!!.join()
        assertEquals(b, repo.active()?.id)
        assertFalse(session.showPlaylists.value)
    }

    @Test
    fun leavingToPlaylistsShowsPlaylists() = runTest {
        bodies = bodies + ("get_vod_streams" to "<html/>")
        session.startManualLoad(a)!!.join()
        session.leaveManualLoadToPlaylists()
        assertNull(session.manualLoad.value)
        assertTrue(session.showPlaylists.value)
    }

    @Test
    fun deletingActiveActivatesOnlyACompletePlaylist() = runTest {
        session.startManualLoad(a)!!.join()
        session.deletePlaylist(repo.all().first { it.id == a }).join()
        assertNull(repo.active()) // B n'a jamais été chargée
    }

    @Test
    fun startupWithIncompleteActiveRunsBlockingLoad() = runTest {
        val seen = Collections.synchronizedList(mutableListOf<ManualLoad?>())
        val watcher = backgroundScope.launch(Dispatchers.Unconfined) { session.manualLoad.collect { seen += it } }
        session.startup().join()
        assertTrue(seen.any { it?.playlistId == a }, "$seen")
        assertTrue(sync.isComplete(a))
        watcher.cancel()
    }

    /** Étape 3 Apple TV : modifier une playlist (règles partagées avec Android). */
    @Test
    fun editRenameAsksNothing() = runTest {
        requests.clear()
        assertEquals(EditResult.Saved, session.edit(a, PlaylistEdit("Salon", "http://a.tld", "moi", "")))
        assertEquals("Salon", repo.all().first { it.id == a }.name)
        assertEquals(emptyList(), requests.toList())
    }

    @Test
    fun editRefusedAccountChangesNothing() = runTest {
        bodies = bodies + ("auth" to app.improvedtv.core.xtream.AUTH_ZERO)
        assertEquals(EditResult.Rejected("Identifiant ou mot de passe refusé."), session.edit(a, PlaylistEdit("A", "http://a.tld", "toi", "")))
        assertEquals("moi", repo.all().first { it.id == a }.username)
        assertEquals(EditResult.Rejected("Donne un nom à la playlist."), session.edit(a, PlaylistEdit(" ", "http://a.tld", "moi", "")))
    }
}
