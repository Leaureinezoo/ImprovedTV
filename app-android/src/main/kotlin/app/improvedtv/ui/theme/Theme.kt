package app.improvedtv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/** Style « Nuit bleutée » (spec 1c) : bleu nuit, accent bleu, focus contrasté pour la télécommande. */
object NuitBleutee {
    val Background = Color(0xFF0F1115)
    val Panel = Color(0xFF151A23)
    val Selected = Color(0xFF22304A)
    val Focus = Color(0xFF2B3A57)
    val FocusOutline = Color(0xFF6FA0FF)
    val Accent = Color(0xFF4F8CFF)
    val Text = Color(0xFFE8E8EA)
    val TextSecondary = Color(0xFF9AA0AA)
}

private val PhoneColors = darkColorScheme(
    primary = NuitBleutee.Accent,
    onPrimary = Color.White,
    primaryContainer = NuitBleutee.Selected,
    onPrimaryContainer = NuitBleutee.Text,
    secondary = NuitBleutee.FocusOutline,
    onSecondary = NuitBleutee.Background,
    secondaryContainer = NuitBleutee.Selected,
    onSecondaryContainer = NuitBleutee.Text,
    background = NuitBleutee.Background,
    onBackground = NuitBleutee.Text,
    surface = NuitBleutee.Background,
    onSurface = NuitBleutee.Text,
    surfaceVariant = NuitBleutee.Panel,
    onSurfaceVariant = NuitBleutee.TextSecondary,
    surfaceContainer = NuitBleutee.Panel,
    surfaceContainerHigh = NuitBleutee.Selected,
    outline = NuitBleutee.FocusOutline,
)

private val TvColors = androidx.tv.material3.darkColorScheme(
    primary = NuitBleutee.Accent,
    onPrimary = Color.White,
    secondaryContainer = NuitBleutee.Selected,
    onSecondaryContainer = NuitBleutee.Text,
    background = NuitBleutee.Background,
    onBackground = NuitBleutee.Text,
    surface = NuitBleutee.Panel,
    onSurface = NuitBleutee.Text,
    surfaceVariant = NuitBleutee.Selected,
    onSurfaceVariant = NuitBleutee.TextSecondary,
    inverseSurface = NuitBleutee.Focus,
    inverseOnSurface = NuitBleutee.Text,
    border = NuitBleutee.FocusOutline,
)

/**
 * Thème des écrans téléphone (Material 3). Couleur de texte par défaut claire : MaterialTheme ne la fixe pas (seule
 * une Surface le fait), et tout texte posé directement sur le fond serait noir, donc invisible.
 */
@Composable
fun ImprovedTvTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = PhoneColors) {
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides NuitBleutee.Text, content = content)
}

/** Thème des écrans télé (Compose for TV) ; le thème Material 3 reste disponible pour les éléments communs. */
@Composable
fun ImprovedTvTvTheme(content: @Composable () -> Unit) = ImprovedTvTheme {
    androidx.tv.material3.MaterialTheme(colorScheme = TvColors) {
        CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides NuitBleutee.Text, content = content)
    }
}
