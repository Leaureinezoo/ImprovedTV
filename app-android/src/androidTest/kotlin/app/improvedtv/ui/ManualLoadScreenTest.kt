package app.improvedtv.ui

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/** Révision du 15/12 : un chargement lancé à la main bloque l'app ; en échec, « Réessayer » ou « Playlists » seulement. */
@RunWith(AndroidJUnit4::class)
class ManualLoadScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("manual-load-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun reloadFromSettings() {
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.onNodeWithContentDescription("Réglages").performClick()
        compose.onNodeWithText("Recharger maintenant").performClick()
        compose.waitUntil(5_000) { has("Chargement de") }
    }

    @Test
    fun backDoesNothingDuringALoad() {
        runBlocking { app.load() }
        app.delayMs = 1_500
        reloadFromSettings()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertTrue(has("Chargement de"), "le retour a quitté le chargement")
        assertTrue(!compose.activity.isFinishing)
    }

    @Test
    fun failureShowsRetryAndPlaylistsOnly() {
        runBlocking { app.load() }
        app.overrides = mapOf("get_vod_streams" to "<html/>")
        reloadFromSettings()
        compose.waitUntil(15_000) { has("Réessayer") }
        assertTrue(has("Playlists"))
        assertTrue(!has("Continuer en arrière-plan"))
        compose.onNodeWithText("Playlists").performClick()
        compose.waitUntil(5_000) { !has("Réessayer") }
    }
}
