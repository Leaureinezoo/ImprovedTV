package app.improvedtv.ui

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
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

/** Révision 1c (15/12) : Réglages > Apparence change le thème de toute l'app, tout de suite. */
@RunWith(AndroidJUnit4::class)
class AppearanceTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("appearance-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    /** Luminance du fond, en bas de l'écran (aucun contenu à cet endroit dans les réglages). */
    private fun backgroundLuminance(): Float {
        compose.waitForIdle()
        val image = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        val pixel = image.getPixel(image.width / 2, image.height - 40)
        return androidx.compose.ui.graphics.Color(pixel).luminance()
    }

    private fun choose(label: String) {
        compose.onNodeWithText("Apparence").performClick()
        compose.waitUntil(5_000) { has(label) }
        compose.onNodeWithText(label).performClick()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { has("Apparence") }
    }

    @Test
    fun appearanceSwitchesBetweenDarkAndLight() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.onNodeWithContentDescription("Réglages").performClick()
        compose.waitUntil(5_000) { has("Apparence") }
        choose("Sombre")
        assertTrue(backgroundLuminance() < 0.1f, "fond sombre attendu")
        choose("Clair")
        assertTrue(backgroundLuminance() > 0.8f, "fond clair attendu")
    }
}
