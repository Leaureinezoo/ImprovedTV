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

    /** Haut ouvre la rangée d'icônes, déjà sur la première (« Audio ») ; plus d'icône « Liste des chaînes ». */
    @Test
    fun upOpensActionsOnAudio() {
        openFullscreen()
        press(Key.DirectionUp)
        compose.onNodeWithText("Audio").assertExists()
        assertEquals(0, compose.onAllNodes(hasText("Liste des chaînes")).fetchSemanticsNodes().size)
    }

    /** Droite zappe (un nouveau flux s'ouvre) ; OK affiche les noms, OK de nouveau le résumé. */
    @Test
    fun rightZapsAndOkShowsInfoThenSummary() {
        openFullscreen()
        val before = app.engine.loads.size
        press(Key.DirectionRight)
        compose.waitUntil(5_000) { app.engine.loads.size > before }
        press(Key.DirectionLeft) // retour sur TF1, seule chaîne du faux guide à avoir un programme
        press(Key.DirectionDown) // masque le bandeau du zap
        press(Key.DirectionCenter)
        compose.onNodeWithText("OK : résumé").assertExists()
        press(Key.DirectionCenter)
        assertEquals(0, compose.onAllNodes(hasText("OK : résumé")).fetchSemanticsNodes().size)
    }

    @Test
    fun audioTrackSwitchesFromActions() {
        openFullscreen()
        press(Key.DirectionUp)               // rangée d'icônes, focus sur « Audio »
        press(Key.DirectionCenter)
        compose.onNodeWithText("Anglais · 5.1 · Dolby Digital").assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(TrackKind.AUDIO to "1:1", app.engine.selections.last())
        compose.onNodeWithTag("tvPlayer").assertExists()
    }
}
