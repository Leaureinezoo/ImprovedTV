package app.improvedtv.security

import androidx.compose.ui.test.assertIsFocused
import android.view.WindowManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.TvInputMode
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/** Révision du 15/12 : playlist protégée (code pour modifier) et contrôle parental (code à chaque accès). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PlaylistProtectionScreensTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("protection-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun loadWith(level: ProtectionLevel): Long {
        val id = runBlocking { app.load() }
        app.container.protection.protect(id, level, "1234")
        runBlocking { app.container.reloadPlaylists() }
        return id
    }

    private fun typeOnPad(code: String) = code.forEach { compose.onNodeWithTag("pinKey$it").performClick() }

    private fun secure() = compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test
    fun parentalPlaylistAsksCodeAtLaunch() {
        loadWith(ProtectionLevel.PARENTAL)
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Entre le code") }
        assertTrue(!has("TF1"), "contenu visible sans le code")
        typeOnPad("1234")
        compose.waitUntil(10_000) { has("TF1") }
    }

    @Test
    fun cancellingTheCodeLeadsToPlaylists() {
        loadWith(ProtectionLevel.PARENTAL)
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Entre le code") }
        compose.onNodeWithText("Annuler").performClick()
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        assertTrue(!has("TF1"))
    }

    @Test
    fun wrongCodeShowsAttemptsLeft() {
        loadWith(ProtectionLevel.PARENTAL)
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Entre le code") }
        typeOnPad("0000")
        compose.waitUntil(5_000) { has("encore 4 essais") }
    }

    @Test
    fun protectedPlaylistShowsOnlyItsName() {
        loadWith(ProtectionLevel.PROTECTED)
        app.container.leaveManualLoadToPlaylists()
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        assertTrue(has("P"))
        assertTrue(!has("d.tld") && !has("moi"), "adresse ou identifiant visibles")
    }

    @Test
    fun editingAProtectedPlaylistAsksTheCode() {
        loadWith(ProtectionLevel.PROTECTED)
        app.container.leaveManualLoadToPlaylists()
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        compose.onNodeWithContentDescription("Modifier P").performClick()
        compose.waitUntil(5_000) { has("Entre le code") }
        typeOnPad("1234")
        compose.waitUntil(5_000) { has("Contrôle parental") && has("Mot de passe") }
    }

    @Test
    fun deletingAProtectedPlaylistNeedsNoCode() {
        loadWith(ProtectionLevel.PARENTAL)
        app.container.leaveManualLoadToPlaylists()
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Ajouter une playlist") }
        compose.onNodeWithContentDescription("Supprimer P").performClick()
        compose.onNodeWithText("Supprimer").performClick()
        compose.waitUntil(10_000) { has("Aucune playlist") }
    }

    @Test
    fun secureFlagOnlyWhileParentalPlaylistOpen() {
        val id = loadWith(ProtectionLevel.PARENTAL)
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(5_000) { has("Entre le code") }
        compose.waitForIdle()
        assertTrue(secure(), "écran non sécurisé sous contrôle parental")
        compose.runOnUiThread { app.container.protection.unprotect(id, "1234") }
        runBlocking { app.container.reloadPlaylists() }
        compose.waitUntil(5_000) { !secure() }
    }

    /** Relecture finale M1 : télécommande sans touches chiffres (box Xiaomi, Fire TV) : flèches et OK suffisent. */
    @Test
    fun tvArrowsAndOkEnterTheCode() {
        loadWith(ProtectionLevel.PARENTAL)
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(5_000) { has("Entre le code") }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("pinKey1").assertIsFocused() }.isSuccess }
        compose.onAllNodes(isRoot())[0].performKeyInput {
            pressKey(Key.DirectionCenter) // 1
            pressKey(Key.DirectionRight); pressKey(Key.DirectionCenter) // 2
            pressKey(Key.DirectionRight); pressKey(Key.DirectionCenter) // 3
            pressKey(Key.DirectionDown); pressKey(Key.DirectionLeft); pressKey(Key.DirectionLeft); pressKey(Key.DirectionCenter) // 4
        }
        compose.waitUntil(10_000) { has("TF1") }
    }

    @Test
    fun tvRemoteDigitsEnterTheCode() {
        loadWith(ProtectionLevel.PARENTAL)
        compose.setContent { TvInputMode { Root(app.container, television = true) } }
        compose.waitUntil(5_000) { has("Entre le code") }
        compose.onAllNodes(isRoot())[0].performKeyInput {
            listOf(Key.One, Key.Two, Key.Three, Key.Four).forEach { pressKey(it) }
        }
        compose.waitUntil(10_000) { has("TF1") }
    }
}
