package app.improvedtv.player

import android.view.WindowManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.core.player.AspectMode
import app.improvedtv.core.player.ViewMode
import app.improvedtv.player.phone.VodPlayerPhoneScreen
import app.improvedtv.player.tv.VodPlayerTvScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** L'écran de veille ne se lance pas pendant une vidéo, et redevient possible en la quittant (retour du 01/01). */
@RunWith(AndroidJUnit4::class)
class ScreenAwakeTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("screen-awake-test.db").container
    private val film = NowPlaying(21, "Intouchables", "http://d.tld/movie/moi/secret/21.mp4", PlayKind.MOVIE)

    private fun awake() = compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0

    private fun check(screen: @Composable () -> Unit) {
        var shown by mutableStateOf(false)
        compose.setContent { if (shown) screen() }
        compose.waitForIdle()
        assertFalse(awake())
        shown = true
        compose.waitUntil(5_000) { awake() }
        shown = false
        compose.waitUntil(5_000) { !awake() }
    }

    @Test fun filmOnTv() = check { VodPlayerTvScreen(app.player, app.playerSettings, film, onBack = {}) }

    @Test fun filmOnPhone() = check { VodPlayerPhoneScreen(app.player, app.playerSettings, film, onBack = {}) }

    /** Aperçu et plein écran du direct : la même surface, sur télé et sur téléphone. */
    @Test fun liveSurface() = check { VideoSurface(app.player, ViewMode.FULLSCREEN, AspectMode.FIT, Modifier.fillMaxSize()) }

    /** De l'aperçu au plein écran, l'écran reste allumé. */
    @Test
    fun previewToFullscreenStaysAwake() {
        var full by mutableStateOf(false)
        compose.setContent {
            if (full) VideoSurface(app.player, ViewMode.FULLSCREEN, AspectMode.FIT) else VideoSurface(app.player, ViewMode.PREVIEW, AspectMode.FIT)
        }
        compose.waitForIdle()
        assertTrue(awake())
        full = true
        compose.waitForIdle()
        assertTrue(awake())
    }
}
