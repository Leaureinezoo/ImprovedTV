package app.improvedtv.player.tv

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TvInputMode
import app.improvedtv.TestHostActivity
import app.improvedtv.player.TrackKind
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** Plein écran du direct sur télé : rangée d'icônes et choix de la piste audio, à la télécommande simulée. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LivePlayerTvScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("live-tv-player-test.db")

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun openFullscreen() {
        runBlocking { app.load() }
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("TF1")).fetchSemanticsNodes().isNotEmpty() }
        press(Key.DirectionCenter) // aperçu
        compose.waitUntil(5_000) { app.engine.loads.isNotEmpty() }
        press(Key.DirectionCenter) // plein écran
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tvPlayer")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun selectedIconShowsItsLabel() {
        openFullscreen()
        press(Key.DirectionRight)
        compose.onNodeWithText("Liste des chaînes").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithText("Audio").assertExists()
    }

    @Test
    fun audioTrackSwitchesFromActions() {
        openFullscreen()
        press(Key.DirectionRight)            // rangée d'icônes, focus sur « Liste des chaînes »
        repeat(2) { press(Key.DirectionRight) } // « Programme TV » est désactivée : on arrive sur « Audio »
        press(Key.DirectionCenter)
        compose.onNodeWithText("Anglais · 5.1 · Dolby Digital").assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(TrackKind.AUDIO to "1:1", app.engine.selections.last())
        compose.onNodeWithTag("tvPlayer").assertExists()
    }
}
