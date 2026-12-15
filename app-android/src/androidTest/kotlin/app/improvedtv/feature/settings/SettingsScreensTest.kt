package app.improvedtv.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Retour du Pixel (15/12) : en bas d'une longue page de réglages, le titre et la flèche de retour avaient défilé hors de l'écran. */
@RunWith(AndroidJUnit4::class)
class SettingsScreensTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("settings-test.db", extraHiddenCategories = 60)

    @Test
    fun backArrowStaysVisibleAtTheBottomOfLanguages() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("TF1")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Réglages").performClick()
        compose.onNodeWithText("Langues").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Cachées automatiquement")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cachées automatiquement").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("DE | Kanal 1", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        repeat(15) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp() } } // tout en bas de la liste
        compose.onNodeWithText("DE | Kanal 60", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Retour").assertIsDisplayed()
        compose.onNodeWithText("Cachées automatiquement").assertIsDisplayed()
    }

    /** Retour du Pixel (15/12) : « Recharger maintenant » affiche un vrai écran de chargement ; l'app revient ensuite. */
    @Test
    fun reloadNowShowsALoadingScreen() {
        runBlocking { app.load() }
        app.delayMs = 300
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("TF1")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Réglages").performClick()
        compose.onNodeWithText("Recharger maintenant").performClick()
        compose.waitUntil(3_000) { compose.onAllNodes(hasText("Chargement de", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Recharger maintenant").assertDoesNotExist() // rien d'autre n'est cliquable
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Chargement de", substring = true)).fetchSemanticsNodes().isEmpty() }
    }

    /** Retour du Pixel (15/12, 2e séance) : voir la version de l'app dans les réglages. */
    @Test
    fun settingsShowAppVersion() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("TF1")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Réglages").performClick()
        val version = compose.activity.packageManager.getPackageInfo(compose.activity.packageName, 0).versionName
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Version $version", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }
}
