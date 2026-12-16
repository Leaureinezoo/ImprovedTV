package app.improvedtv.player

import app.improvedtv.core.player.SubtitlePrefs
import app.improvedtv.core.player.SubtitleBackground
import app.improvedtv.core.player.SubtitleSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.TestHostActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Retour du Pixel (15/12) : réglages des sous-titres (Petit / Moyen / Grand, couleur des lettres, fond ou pas). */
@RunWith(AndroidJUnit4::class)
class SubtitleOverlayTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val cue = listOf(Cue.Builder().setText("Bonjour Driss").build())

    private var prefs by mutableStateOf(SubtitlePrefs())

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalSubtitlePrefs provides prefs) {
                Box(Modifier.size(400.dp, 225.dp)) { SubtitleOverlay(cue, 1200, 675) }
            }
        }
    }

    private fun textHeight(): Float = compose.onNodeWithText("Bonjour Driss").fetchSemanticsNode().boundsInRoot.height

    @Test
    fun sizeFollowsSettings() {
        prefs = SubtitlePrefs(size = SubtitleSize.SMALL)
        show()
        val small = textHeight()
        compose.runOnUiThread { prefs = SubtitlePrefs(size = SubtitleSize.LARGE) }
        compose.waitForIdle()
        assertTrue(textHeight() > small * 1.5f, "petit $small, grand ${textHeight()}")
    }

    @Test
    fun backgroundCanBeRemoved() {
        prefs = SubtitlePrefs(background = SubtitleBackground.TRANSLUCENT)
        show()
        compose.onNodeWithTag("subtitleBackground").assertExists()
        compose.runOnUiThread { prefs = SubtitlePrefs(background = SubtitleBackground.NONE) }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasTestTag("subtitleBackground")).fetchSemanticsNodes().size)
    }
}
