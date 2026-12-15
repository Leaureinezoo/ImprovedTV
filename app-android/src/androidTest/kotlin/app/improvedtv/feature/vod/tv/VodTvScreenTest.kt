package app.improvedtv.feature.vod.tv

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import kotlin.test.assertTrue

/** Films sur télé (phase 1c-2), à la télécommande simulée : onglets, affiche, reprise, maintien de la touche droite. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class VodTvScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("vod-tv-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun press(key: Key) {
        compose.onAllNodes(isRoot())[0].performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun openFilmsTab(started: Boolean) {
        val p = runBlocking { app.load() }
        if (started) app.container.userData.saveMovieProgress(p, 21, 42_000, 100_000)
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(10_000) { has("TF1") }
        compose.waitForIdle()
        repeat(2) { press(Key.DirectionUp) }      // barre du haut
        repeat(4) { press(Key.DirectionLeft) }    // onglet « Direct », le plus à gauche
        press(Key.DirectionRight)                 // « Films »
        press(Key.DirectionCenter)
        compose.waitUntil(10_000) { has("Intouchables") }
    }

    @Test
    fun tabsSwitchBetweenLiveFilmsSeries() {
        openFilmsTab(started = false)
        assertTrue(has("Ajoutés récemment"))
    }

    /** Révision 1c (15/12) : OK sur l'affiche ouvre la fiche, le focus est sur « Reprendre à … », OK reprend. */
    @Test
    fun okOnPosterOpensFicheThenOkResumes() {
        openFilmsTab(started = true)
        compose.waitForIdle()
        press(Key.DirectionCenter) // première affiche (Reprendre) : Intouchables
        compose.waitUntil(5_000) { has("Reprendre à 0:42") }
        compose.waitForIdle()
        press(Key.DirectionCenter) // le bouton principal a le focus
        compose.waitUntil(5_000) { app.engine.loads.isNotEmpty() }
        assertTrue(app.engine.loads.last().endsWith("/21.mp4"))
        assertTrue(42_000L in app.engine.seeks)
    }

    @Test
    fun holdingRightSeeksFaster() {
        openFilmsTab(started = true)
        compose.waitForIdle()
        press(Key.DirectionCenter) // fiche
        compose.waitUntil(5_000) { has("Depuis le début") }
        compose.onNodeWithText("Depuis le début").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("vodTvPlayer")).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread { app.engine.listener?.onFirstFrame() }
        compose.waitForIdle()
        compose.onAllNodes(isRoot())[0].performKeyInput {
            keyDown(Key.DirectionRight)
            advanceEventTime(1_500)
            keyUp(Key.DirectionRight)
        }
        compose.waitForIdle()
        val steps = app.engine.seeks.zipWithNext { a, b -> b - a }
        assertTrue(steps.any { it >= 30_000L }, "pas : $steps")
        // Relecture finale : maintenir la touche ne rouvre pas le flux à chaque répétition (fournisseur à une connexion).
        assertTrue(app.engine.seeks.size <= 3, "${app.engine.seeks.size} déplacements : ${app.engine.seeks}")
    }

    /** Relecture finale : retour dans Films ne quitte pas l'app : grille → catégories → onglet Direct. */
    @Test
    fun backFromFilmsGoesToCategoriesThenLive() {
        openFilmsTab(started = false)
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertTrue(!compose.activity.isFinishing, "l'app s'est fermée")
        assertTrue(has("Intouchables"), "toujours dans Films")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { has("Le JT") } // onglet Direct : la liste des chaînes et leur programme
        assertTrue(!compose.activity.isFinishing, "l'app s'est fermée")
    }
}
