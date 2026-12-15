package app.improvedtv.feature.series

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.core.userdata.EpisodeRef
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Séries sur téléphone (phase 1c-2) : reprise d'un épisode, épisode suivant avec compte à rebours annulable. */
@RunWith(AndroidJUnit4::class)
class SeriesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("series-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun openLupin(startedEpisode: Boolean) {
        val p = runBlocking { app.load() }
        if (startedEpisode) app.container.userData.saveEpisodeProgress(p, 3002, EpisodeRef(30, 1, 2, "Chapitre 2", "mkv"), 30_000, 100_000)
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.onNodeWithText("Séries").performClick()
        compose.waitUntil(10_000) { has("Lupin") }
        compose.onAllNodes(hasText("Lupin"))[0].performClick()
        compose.waitUntil(10_000) { has("Chapitre 1") }
    }

    private fun playFirstEpisodeToTheEnd() {
        compose.onNodeWithText("Chapitre 1", substring = true).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("vodPlayer")).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread {
            app.engine.listener?.onFirstFrame()
            app.engine.position = app.engine.duration // une vraie fin arrive à la durée de l'épisode
            app.engine.listener?.onEnded()
        }
        compose.waitUntil(5_000) { has("Épisode suivant") }
    }

    @Test
    fun resumeButtonPlaysTheStartedEpisode() {
        openLupin(startedEpisode = true)
        compose.onNodeWithText("Reprendre S1 E2", substring = true).performClick()
        compose.waitUntil(5_000) { app.engine.loads.isNotEmpty() }
        assertTrue(app.engine.loads.last().endsWith("/3002.mkv"))
        assertEquals(30_000L, app.engine.seeks.last())
    }

    @Test
    fun nextEpisodeCountdownCanBeCancelled() {
        openLupin(startedEpisode = false)
        playFirstEpisodeToTheEnd()
        compose.onNodeWithText("Annuler").performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
        assertEquals(1, app.engine.loads.size)
        assertTrue(!has("Épisode suivant dans")) // plus de compte à rebours
        compose.waitUntil(5_000) { has("Épisode suivant S1 E2") } // la fiche de la série propose la suite
    }

    @Test
    fun nextEpisodeStartsAfterCountdown() {
        openLupin(startedEpisode = false)
        playFirstEpisodeToTheEnd()
        compose.waitUntil(15_000) { app.engine.loads.size == 2 }
        assertTrue(app.engine.loads.last().endsWith("/3002.mkv"))
    }
}
