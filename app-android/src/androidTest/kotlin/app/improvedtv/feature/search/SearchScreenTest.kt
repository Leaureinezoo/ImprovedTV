package app.improvedtv.feature.search

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.TvInputMode
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Recherche sur téléphone (phase 1c-2) : la loupe ouvre la recherche ; une série trouvée ouvre ses épisodes. */
@RunWith(AndroidJUnit4::class)
class SearchScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("search-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun searchFromPhoneOpensSeries() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.onNodeWithContentDescription("Rechercher").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput("lupin")
        compose.waitUntil(5_000) { has("Lupin") }
        compose.onNodeWithText("Lupin").performClick()
        compose.waitUntil(10_000) { has("Chapitre 1") }
    }

    /** Relecture finale (télé) : recherche → chaîne → retour ramène aux trois colonnes, aperçu en cours (spec §2). */
    @Test
    fun tvChannelFromSearchBacksToLiveColumns() {
        runBlocking { app.load() }
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(10_000) { has("TF1") }
        // Boutons de la télé : déclenchés comme par OK (ils ne répondent pas au toucher).
        compose.onNodeWithContentDescription("Rechercher").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput("tf1")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("TF1")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("TF1").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tvPlayer")).fetchSemanticsNodes().isNotEmpty() }
        // Retour ferme d'abord le bandeau du plein écran, puis quitte le plein écran.
        repeat(3) {
            if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tvPlayer")).fetchSemanticsNodes().isNotEmpty()) {
                compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
                compose.waitForIdle()
            }
        }
        kotlin.test.assertTrue(compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty(), "retour sur la recherche")
        compose.waitUntil(5_000) { has("Le JT") }
        kotlin.test.assertEquals(0, app.engine.stops, "l'aperçu a été arrêté")
    }
}
