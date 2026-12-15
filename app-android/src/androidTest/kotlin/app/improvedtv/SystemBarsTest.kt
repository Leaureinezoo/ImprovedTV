package app.improvedtv

import androidx.core.view.WindowCompat
import app.improvedtv.ui.theme.ThemeMode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/**
 * Retour du Pixel (15/12) : les icônes des barres système (heure, batterie, barre de gestes) doivent se lire sur le
 * fond de l'app. Thème sombre : icônes claires ; thème clair (révision 1c) : icônes foncées.
 */
@RunWith(AndroidJUnit4::class)
class SystemBarsTest {
    private val app: ImprovedTvApp get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ImprovedTvApp

    /** Le choix passe par Réglages > Apparence (le conteneur de l'app vit le temps du processus). */
    @After
    fun backToSystem() {
        app.container.appearance.set(ThemeMode.SYSTEM)
    }

    private fun iconsAreDark(theme: ThemeMode): Pair<Boolean, Boolean> {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { app.container.appearance.set(theme) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var result = false to false
            scenario.onActivity { activity ->
                val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                result = bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars
            }
            return result
        }
    }

    @Test
    fun systemBarIconsAreLightOnTheDarkTheme() {
        assertEquals(false to false, iconsAreDark(ThemeMode.DARK))
    }

    @Test
    fun systemBarIconsAreDarkOnTheLightTheme() {
        assertEquals(true to true, iconsAreDark(ThemeMode.LIGHT))
    }
}
