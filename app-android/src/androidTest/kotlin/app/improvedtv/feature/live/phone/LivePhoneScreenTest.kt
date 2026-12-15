package app.improvedtv.feature.live.phone

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/** Direct sur téléphone, version B : base de test dédiée, fournisseur et lecteur simulés. */
@RunWith(AndroidJUnit4::class)
class LivePhoneScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("live-phone-test.db")

    private fun show() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { compose.onAllNodesWithTextExists("TF1") }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextExists(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun rowShowsCleanNameBadgeAndNow() {
        show()
        compose.onNodeWithText("TF1").assertExists()
        compose.onNodeWithText("FHD").assertExists()
        compose.onNodeWithText("Le JT").assertExists()
    }

    @Test
    fun tapOpensFullscreenOnThatChannel() {
        show()
        compose.onNodeWithText("TF1").performClick()
        compose.waitUntil(5_000) { app.engine.loads.isNotEmpty() }
        compose.onNodeWithTag("livePlayer").assertExists()
        assertTrue(app.engine.loads.single().endsWith("/10.ts"))
    }

    @Test
    fun swipeUpZapsToNextChannel() {
        show()
        compose.onNodeWithText("TF1").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("livePlayer")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithTag("livePlayer").performTouchInput { swipeUp() }
        compose.waitUntil(5_000) { app.engine.loads.size == 2 }
        assertTrue(app.engine.loads.last().endsWith("/12.ts"))
    }

    private fun openPlayer() {
        show()
        compose.onNodeWithText("TF1").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("livePlayer")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    /** Retour du Pixel (15/12) : l'écran s'assombrissait puis se verrouillait pendant la lecture. */
    @Test
    fun screenStaysOnWhileWatching() {
        openPlayer()
        val flags = compose.activity.window.attributes.flags
        assertTrue(flags and android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
    }

    /** Retour du Pixel (15/12) : pas de paysage imposé, le lecteur suit la rotation du téléphone. */
    @Test
    fun playerFollowsPhoneRotation() {
        openPlayer()
        kotlin.test.assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, compose.activity.requestedOrientation)
    }

    /** Retour du Pixel (15/12) : au retour à la liste, la vidéo restait visible une seconde par-dessus le menu. */
    @Test
    fun backLeavesThePlayerAtOnce() {
        openPlayer()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("livePlayer").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
    }
}
