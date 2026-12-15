package app.improvedtv.ui.theme

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.TestHostActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** Retour du Pixel (15/12) : textes noirs invisibles sur le fond « Nuit bleutée ». Le texte par défaut doit être clair. */
@RunWith(AndroidJUnit4::class)
class ThemeColorsTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()

    @Test
    fun phoneTextIsLightByDefault() {
        var color = Color.Unspecified
        compose.setContent { ImprovedTvTheme { val c = androidx.compose.material3.LocalContentColor.current; SideEffect { color = c } } }
        compose.waitForIdle()
        assertEquals(DarkPalette.text, color)
    }

    /** Révision 1c (15/12) : en thème clair, le texte par défaut est foncé. */
    @Test
    fun lightThemeTextIsDark() {
        var phone = Color.Unspecified
        var tv = Color.Unspecified
        compose.setContent {
            ImprovedTvTvTheme(dark = false) {
                val p = androidx.compose.material3.LocalContentColor.current
                val t = androidx.tv.material3.LocalContentColor.current
                SideEffect { phone = p; tv = t }
            }
        }
        compose.waitForIdle()
        assertEquals(LightPalette.text, phone)
        assertEquals(LightPalette.text, tv)
    }

    @Test
    fun tvTextIsLightByDefault() {
        var phone = Color.Unspecified
        var tv = Color.Unspecified
        compose.setContent {
            ImprovedTvTvTheme {
                val p = androidx.compose.material3.LocalContentColor.current
                val t = androidx.tv.material3.LocalContentColor.current
                SideEffect { phone = p; tv = t }
            }
        }
        compose.waitForIdle()
        assertEquals(DarkPalette.text, phone)
        assertEquals(DarkPalette.text, tv)
    }
}
