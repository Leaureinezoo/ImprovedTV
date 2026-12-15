package app.improvedtv

import app.improvedtv.core.sync.StepStatus
import app.improvedtv.core.sync.SyncStep
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Révision du 15/12 : tout chargement manuel bloque l'app jusqu'au bout ; en échec, Réessayer ou Playlists. */
class ManualLoadTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + VOD_CATALOG)
    private val c = app.container

    @Test
    fun manualLoadBlocksUntilAllStepsDone() = runTest {
        val p = app.loadedPlaylist()
        val job = assertNotNull(c.startManualLoad(p))
        assertNotNull(c.manualLoad.value) // l'écran bloquant est là dès le départ
        job.join()
        assertNull(c.manualLoad.value)
    }

    @Test
    fun failedManualLoadStaysUntilRetry() = runTest {
        val p = app.loadedPlaylist()
        app.bodies = app.bodies + ("get_vod_streams" to "<html/>")
        c.startManualLoad(p)!!.join()
        val load = assertNotNull(c.manualLoad.value)
        assertEquals(setOf(SyncStep.MOVIES), load.failedSteps)
        assertEquals(StepStatus.DONE, load.progress.getValue(SyncStep.SERIES).status)
        assertTrue("secret" !in load.failure.orEmpty())
    }

    @Test
    fun retryRerunsOnlyFailedSteps() = runTest {
        val p = app.loadedPlaylist()
        val good = app.bodies.getValue("get_vod_streams")
        app.bodies = app.bodies + ("get_vod_streams" to "<html/>")
        c.startManualLoad(p)!!.join()
        app.bodies = app.bodies + ("get_vod_streams" to good)
        app.requests.clear()
        c.retryManualLoad()!!.join()
        assertNull(c.manualLoad.value)
        assertTrue("get_vod_streams" in app.requests, "${app.requests}")
        assertFalse("get_live_streams" in app.requests || "get_series" in app.requests || "xmltv" in app.requests, "${app.requests}")
    }

    @Test
    fun leavingToPlaylistsClearsTheLoad() = runTest {
        val p = app.loadedPlaylist()
        app.bodies = app.bodies + ("get_vod_streams" to "<html/>")
        c.startManualLoad(p)!!.join()
        c.leaveManualLoadToPlaylists()
        assertNull(c.manualLoad.value)
        assertTrue(c.showPlaylists.first())
    }
}
