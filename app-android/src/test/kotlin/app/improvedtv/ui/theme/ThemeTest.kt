package app.improvedtv.ui.theme

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeTest {
    @Test
    fun darkPaletteMatchesSpec() {
        val p = DarkPalette
        assertEquals(0xFF0F1115.toInt(), p.background.toArgb())
        assertEquals(0xFF151A23.toInt(), p.panel.toArgb())
        assertEquals(0xFF22304A.toInt(), p.selected.toArgb())
        assertEquals(0xFF2B3A57.toInt(), p.focus.toArgb())
        assertEquals(0xFF6FA0FF.toInt(), p.focusOutline.toArgb())
        assertEquals(0xFF4F8CFF.toInt(), p.accent.toArgb())
        assertEquals(0xFFE8E8EA.toInt(), p.text.toArgb())
        assertEquals(0xFF9AA0AA.toInt(), p.textSecondary.toArgb())
        assertTrue(p.dark)
    }

    /** Révision 1c (15/12) : thème clair ; tout reste lisible (contraste WCAG AA, 4,5:1 pour le texte). */
    @Test
    fun bothPalettesAreReadable() {
        for (p in listOf(DarkPalette, LightPalette)) {
            for (surface in listOf(p.background, p.panel)) {
                assertTrue(contrast(p.text, surface) >= 7.0, "texte sur ${surface.toArgb().toUInt().toString(16)} (${p.dark})")
                assertTrue(contrast(p.textSecondary, surface) >= 4.5, "texte secondaire (${p.dark})")
            }
            assertTrue(contrast(p.accent, p.background) >= 3.0, "accent (${p.dark})")
            assertTrue(contrast(p.focusOutline, p.background) >= 3.0, "contour de focus (${p.dark})")
            assertTrue(contrast(androidx.compose.ui.graphics.Color.White, p.accent) >= 3.0, "texte des boutons (${p.dark})")
            assertTrue(contrast(p.text, p.focus) >= 4.5, "texte sur le focus (${p.dark})")
        }
        assertTrue(!LightPalette.dark)
    }

    private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return maxOf(la, lb) / minOf(la, lb)
    }

    /** Spec 1c : de vraies icônes, jamais d'emoji — ni dans les textes, ni dans le code de l'interface. */
    @Test
    fun noEmojiInStrings() {
        val sources = File("src/main").walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.toList()
        assertTrue(sources.any { it.name == "strings.xml" }, "lancé depuis le dossier du module")
        val offenders = sources.flatMap { file ->
            file.readText().codePoints().toArray().filter(::isEmoji).map { "${file.path} : U+%04X".format(it) }
        }
        assertEquals(emptyList(), offenders)
    }

    private fun isEmoji(cp: Int) = cp >= 0x1F000 || cp in 0x2600..0x27BF || cp == 0xFE0F
}
