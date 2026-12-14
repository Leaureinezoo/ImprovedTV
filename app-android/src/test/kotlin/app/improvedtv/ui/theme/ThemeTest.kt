package app.improvedtv.ui.theme

import androidx.compose.ui.graphics.toArgb
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeTest {
    @Test
    fun paletteMatchesSpec() {
        assertEquals(0xFF0F1115.toInt(), NuitBleutee.Background.toArgb())
        assertEquals(0xFF151A23.toInt(), NuitBleutee.Panel.toArgb())
        assertEquals(0xFF22304A.toInt(), NuitBleutee.Selected.toArgb())
        assertEquals(0xFF2B3A57.toInt(), NuitBleutee.Focus.toArgb())
        assertEquals(0xFF6FA0FF.toInt(), NuitBleutee.FocusOutline.toArgb())
        assertEquals(0xFF4F8CFF.toInt(), NuitBleutee.Accent.toArgb())
        assertEquals(0xFFE8E8EA.toInt(), NuitBleutee.Text.toArgb())
        assertEquals(0xFF9AA0AA.toInt(), NuitBleutee.TextSecondary.toArgb())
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
