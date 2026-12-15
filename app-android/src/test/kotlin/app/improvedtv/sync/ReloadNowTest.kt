package app.improvedtv.sync

import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Retour du Pixel (15/12) : « Recharger maintenant » doit afficher un vrai écran de chargement jusqu'à la fin. */
class ReloadNowTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp()

    @Test
    fun loadingScreenShownUntilTheWholeReloadIsDone() = runTest {
        app.loadedPlaylist()
        app.requests.clear()
        app.delayMs = 50
        val job = assertNotNull(app.container.reloadNow())
        assertNotNull(app.container.manualLoad.value)
        job.join()
        assertNull(app.container.manualLoad.value)
        assertTrue("get_series" in app.requests) // tout a été rechargé, séries comprises
    }

    @Test
    fun secondRequestWhileReloadingIsIgnored() = runTest {
        app.loadedPlaylist()
        app.delayMs = 50
        val first = assertNotNull(app.container.reloadNow())
        assertNull(app.container.reloadNow())
        first.join()
        assertEquals(null, app.container.manualLoad.value)
    }
}
