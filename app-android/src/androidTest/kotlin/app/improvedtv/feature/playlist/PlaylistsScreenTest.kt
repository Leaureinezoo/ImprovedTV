package app.improvedtv.feature.playlist

import androidx.compose.ui.test.performTextReplacement
import app.improvedtv.TvInputMode
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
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
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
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

    /** Relecture finale C2 : premier lancement, ajout, une étape échoue, « Playlists » → l'écran Playlists, pas l'accueil. */
    @Test
    fun addFromFirstLaunchThenFailureStaysOnPlaylists() {
        runBlocking { app.container.reloadPlaylists() }
        app.overrides = mapOf("get_vod_streams" to "<html/>")
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        compose.onNodeWithText("Ajouter une playlist").performClick()
        compose.waitUntil(5_000) { has("Se connecter") }
        compose.onNode(hasText("Adresse du serveur ou de la playlist") and hasSetTextAction())
            .performTextInput("http://d.tld/get.php?username=moi&password=secret")
        compose.onNodeWithText("Se connecter").performClick()
        compose.waitUntil(20_000) { has("Chargement incomplet") || compose.onAllNodes(hasText("Playlists") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Playlists") and hasClickAction()).performClick()
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        Thread.sleep(500)
        compose.waitForIdle()
        assertTrue(has("Ajouter une playlist") && !has("TF1"), "l'accueil s'est ouvert à moitié chargé")
        // Second passage : le formulaire s'ouvre vide et ne se referme pas tout seul.
        compose.onNodeWithText("Ajouter une playlist").performClick()
        compose.waitUntil(5_000) { has("Se connecter") }
        Thread.sleep(500)
        compose.waitForIdle()
        assertTrue(has("Se connecter") && !has("secret"))
    }

    /** Relecture finale I4 : le retour système sur l'écran Playlists central revient à l'accueil. */
    @Test
    fun systemBackOnPlaylistsGoesHome() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.runOnUiThread { app.container.openPlaylistsScreen() }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { has("TF1") && !has("Ajouter une playlist") }
    }

    /** Relecture finale I5 : à la télécommande, droite passe de la playlist à ses boutons (Modifier, Supprimer). */
    @Test
    fun tvRemoteReachesTheRowButtons() {
        runBlocking { app.load() }
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(10_000) { has("TF1") }
        compose.runOnUiThread { app.container.openPlaylistsScreen() }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        compose.onNode(hasText("P") and hasClickAction()).requestFocus()
        compose.onAllNodes(isRoot())[0].performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithContentDescription("Modifier P").assertIsFocused()
    }

    /** Révision du 15/12 (Pixel) : nom, adresse, identifiant et mot de passe modifiables. */
    @Test
    fun editDialogRenamesThePlaylist() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.runOnUiThread { app.container.openPlaylistsScreen() }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        compose.onNodeWithContentDescription("Modifier P").performClick()
        compose.waitUntil(5_000) { has("Adresse du serveur") }
        assertTrue(has("http://d.tld") && has("moi"))
        compose.onNode(hasText("Nom") and hasSetTextAction()).performTextReplacement("Salon")
        compose.onNodeWithText("Enregistrer").performClick()
        compose.waitUntil(5_000) { has("Salon") && !has("Adresse du serveur") }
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
