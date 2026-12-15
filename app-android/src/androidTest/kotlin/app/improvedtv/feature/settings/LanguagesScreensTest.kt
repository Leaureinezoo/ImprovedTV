package app.improvedtv.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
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

/** Écran Langues refait (révision du 15/12, maquette validée). */
@RunWith(AndroidJUnit4::class)
class LanguagesScreensTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("languages-test.db")

    private fun waitText(text: String, timeoutMs: Long = 5_000) =
        compose.waitUntil(timeoutMs) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun openLanguages() {
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Réglages")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Réglages").performClick()
        compose.onNodeWithText("Langues").performClick()
        waitText("Montrées automatiquement")
    }

    @Test
    fun mainScreenShowsTheFourListsWithCounts() {
        runBlocking { app.load() }
        openLanguages()
        // FR | Généraliste, FR | Films, FR | Séries montrées ; « Événements » (sans langue) cachée.
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Montrées automatiquement") and hasText("3", substring = false)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("Cachées automatiquement") and hasText("1", substring = false)).assertIsDisplayed()
        compose.onNode(hasText("Montrées manuellement") and hasText("0", substring = false)).assertIsDisplayed()
        compose.onNode(hasText("Cachées manuellement") and hasText("0", substring = false)).assertIsDisplayed()
        compose.onNodeWithText("Catégories sans langue").assertIsDisplayed()
        // Une liste : la catégorie, « sans langue » et « Montrer » ; la montrer la fait passer en manuel.
        compose.onNodeWithText("Cachées automatiquement").performClick()
        waitText("Événements")
        compose.onNodeWithText("sans langue").assertIsDisplayed()
        compose.onNodeWithText("Montrer").performClick()
        waitText("Aucune catégorie ici.")
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Montrées manuellement") and hasText("1", substring = false)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun checkAllThenUncheckAll() {
        runBlocking { app.load() }
        openLanguages()
        compose.onNodeWithText("Langues sélectionnées").performClick()
        waitText("Tout cocher")
        compose.onNodeWithText("Tout cocher").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isToggleable() and isOff()).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Tout décocher").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isToggleable() and isOn()).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Retour").performClick()
        waitText("Aucune")
        compose.onNodeWithText("Langues sélectionnées").performClick()
        waitText("Tout cocher")
        compose.onNodeWithText("Tout cocher").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isToggleable() and isOff()).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Retour").performClick()
        // « Événements » (sans langue) montrée : le direct a changé, en quittant Langues le guide est rechargé (bloquant).
        compose.onNodeWithText("Montrées").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Montrées automatiquement") and hasText("4", substring = false)).fetchSemanticsNodes().isNotEmpty()
        }
        app.delayMs = 1_500
        compose.onNodeWithContentDescription("Retour").performClick()
        waitText("Chargement de")
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Chargement de", substring = true)).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun resetAsksConfirmation() {
        runBlocking { app.load() }
        app.container.languages.setKeptLanguages(setOf("de"))
        openLanguages()
        waitText("Allemand")
        compose.onNodeWithText("Réinitialiser…").performClick()
        compose.onNodeWithText("Revenir aux langues par défaut").performClick()
        compose.onNodeWithText("Revenir aux langues par défaut ?").assertIsDisplayed()
        compose.onNodeWithText("Annuler").performClick()
        compose.onNodeWithText("Allemand").assertIsDisplayed() // rien n'a changé
        compose.onNodeWithText("Réinitialiser…").performClick()
        compose.onNodeWithText("Revenir aux langues par défaut").performClick()
        compose.onNodeWithText("Confirmer").performClick()
        waitText("Anglais, États-Unis, Français")
    }
}
