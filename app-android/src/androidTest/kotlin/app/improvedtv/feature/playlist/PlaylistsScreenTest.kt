package app.improvedtv.feature.playlist

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/** Révision du 15/12 : écran Playlists central (premier lancement, retour après un échec de chargement). */
@RunWith(AndroidJUnit4::class)
class PlaylistsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("playlists-hub-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun firstLaunchShowsPlaylistsWithAdd() {
        runBlocking { app.container.reloadPlaylists() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        assertTrue(has("Aucune playlist"))
        assertTrue(has("Playlists"))
    }

    @Test
    fun failedLoadLeadsToPlaylists() {
        runBlocking { app.load() }
        app.overrides = mapOf("get_vod_streams" to "<html/>")
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.onNodeWithContentDescription("Réglages").performClick()
        compose.onNodeWithText("Recharger maintenant").performClick()
        compose.waitUntil(15_000) { has("Réessayer") }
        compose.onNodeWithText("Playlists").performClick()
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        assertTrue(has("Active"))
    }
}
