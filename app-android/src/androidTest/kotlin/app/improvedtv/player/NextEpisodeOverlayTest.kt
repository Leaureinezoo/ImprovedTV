package app.improvedtv.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.TestHostActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** Relecture finale : le compte à rebours de l'épisode suivant ne tourne pas quand l'app n'est pas visible. */
@RunWith(AndroidJUnit4::class)
class NextEpisodeOverlayTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Test
    fun countdownWaitsWhileAppHidden() {
        val owner = Owner().apply { registry.currentState = Lifecycle.State.CREATED } // app en arrière-plan
        var played = 0
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                NextEpisodeOverlay("S1 E2 · Chapitre 2", onPlayNow = { played++ }, onCancel = {}, seconds = 2)
            }
        }
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        assertEquals(0, played)
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitUntil(5_000) { played == 1 }
    }
}
