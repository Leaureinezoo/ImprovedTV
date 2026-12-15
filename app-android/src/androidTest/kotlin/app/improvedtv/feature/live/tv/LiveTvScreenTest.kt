package app.improvedtv.feature.live.tv

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TvInputMode
import app.improvedtv.TestHostActivity
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/** Direct sur télé (rendu télé forcé) : touches de la télécommande simulées, lecteur simulé. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LiveTvScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("live-tv-test.db")

    private fun show() {
        runBlocking { app.load() }
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("TF1")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** Point de vigilance n° 1 : le focus reste sur la même chaîne quand les lignes « en ce moment » sont relues. */
    @Test
    fun focusStaysOnSameChannelWhenNowLinesUpdate() {
        show()
        press(Key.DirectionDown)
        compose.onNode(hasText("France 2") and isFocused(), useUnmergedTree = false).assertExists()
        runBlocking { app.container.playlistsState.value!!.first { it.isActive }.let { app.container.sync.refreshGuide(it.id) } }
        compose.waitForIdle()
        compose.onNode(hasText("France 2") and isFocused()).assertExists()
    }

    @Test
    fun firstOkPreviewsSecondOkGoesFullscreenWithOneStream() {
        show()
        press(Key.DirectionCenter)
        compose.waitUntil(5_000) { app.engine.loads.isNotEmpty() }
        press(Key.DirectionCenter)
        compose.waitForIdle()
        assertTrue(app.engine.loads.size == 1 && app.engine.loads.single().endsWith("/10.ts"))
    }

    @Test
    fun toSortEntryListsUnsortedCategoriesWithShowHide() {
        show()
        press(Key.DirectionLeft)
        repeat(3) { press(Key.DirectionDown) }
        compose.onNodeWithText("Événements").assertExists()
        compose.onNodeWithText("Montrer").assertExists()
        compose.onNodeWithText("Cacher").assertExists()
    }

    /** Revue finale C1 : l'engrenage répond à OK même après avoir parcouru les chaînes ; « haut » ne l'y fait pas perdre. */
    @Test
    fun okOnGearOpensSettings() {
        show()
        press(Key.DirectionDown)
        repeat(3) { press(Key.DirectionUp) }    // barre du haut, puis un appui de trop : le focus ne disparaît pas
        repeat(6) { press(Key.DirectionRight) } // jusqu'à l'engrenage, le plus à droite
        press(Key.DirectionCenter)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Recharger maintenant")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(app.engine.loads.isEmpty()) // aucun aperçu lancé
    }

    /** Revue finale C1 : OK sur « Montrer » montre la catégorie, sans lancer d'aperçu. */
    @Test
    fun okOnShowMovesTheCategoryOutOfToSort() {
        show()
        press(Key.DirectionDown)                // une chaîne a été surlignée
        press(Key.DirectionLeft)
        repeat(3) { press(Key.DirectionDown) }  // « À trier (1) »
        press(Key.DirectionRight)
        repeat(2) { press(Key.DirectionDown) }  // bouton « Montrer »
        press(Key.DirectionCenter)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("À trier (1)")).fetchSemanticsNodes().isEmpty() }
        assertTrue(app.engine.loads.isEmpty())
    }

    /** Revue finale I6 : retour (gestionnaire d'Android, retour prédictif) depuis la fiche revient à la liste, aperçu en cours. */
    @Test
    fun backFromSheetReturnsToChannels() {
        show()
        press(Key.DirectionCenter)
        compose.waitUntil(5_000) { app.engine.loads.isNotEmpty() }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNode(hasText("TF1") and isFocused()).assertExists()
        assertTrue(app.engine.loads.size == 1)
    }
}
