package app.improvedtv.feature.programme

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.TvInputMode
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Programme TV sur télé (phase 1c-2) : depuis la fiche de la chaîne, à la télécommande simulée. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ProgrammeScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("programme-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun press(key: Key) {
        compose.onAllNodes(isRoot())[0].performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun sheetButtonOpensProgramme() {
        runBlocking { app.load() }
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(10_000) { has("TF1") }
        compose.waitForIdle()
        press(Key.DirectionRight) // de la chaîne aux boutons de la fiche (« Favori »)
        press(Key.DirectionRight) // « Programme TV »
        press(Key.DirectionCenter)
        compose.waitUntil(5_000) { has("Aujourd'hui") }
        compose.waitUntil(5_000) { has("Le JT") }
    }
}
