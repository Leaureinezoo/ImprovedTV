package app.improvedtv

import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertFalse

/**
 * Retour du Pixel (15/12) : sur un téléphone en mode clair, l'app demandait des barres système « claires » (heure,
 * batterie et barre de gestes en gris foncé), illisibles sur le fond bleu nuit. Icônes claires, fond de l'app dessous.
 */
@RunWith(AndroidJUnit4::class)
class SystemBarsTest {
    @Test
    fun systemBarIconsAreLightOnTheDarkBackground() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                assertFalse(bars.isAppearanceLightStatusBars, "icônes de la barre d'état")
                assertFalse(bars.isAppearanceLightNavigationBars, "barre de navigation")
            }
        }
    }
}
