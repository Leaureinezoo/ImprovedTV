package app.improvedtv.ui.theme

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Couleurs d'un thème. Le sombre est le style « Nuit bleutée » de la spec 1c ; le clair garde la disposition. */
data class AppPalette(
    val background: Color,
    val panel: Color,
    val selected: Color,
    val focus: Color,
    val focusOutline: Color,
    val accent: Color,
    val text: Color,
    val textSecondary: Color,
    val dark: Boolean,
)

val DarkPalette = AppPalette(
    background = Color(0xFF0F1115),
    panel = Color(0xFF151A23),
    selected = Color(0xFF22304A),
    focus = Color(0xFF2B3A57),
    focusOutline = Color(0xFF6FA0FF),
    accent = Color(0xFF4F8CFF),
    text = Color(0xFFE8E8EA),
    textSecondary = Color(0xFF9AA0AA),
    dark = true,
)

/** Thème clair (révision 1c du 15/12) : bleu plus foncé, lisible sur fond blanc. */
val LightPalette = AppPalette(
    background = Color(0xFFF6F7F9),
    panel = Color(0xFFFFFFFF),
    selected = Color(0xFFE3ECFF),
    focus = Color(0xFFD6E2FF),
    focusOutline = Color(0xFF2F6BEA),
    accent = Color(0xFF2F6BEA),
    text = Color(0xFF14161A),
    textSecondary = Color(0xFF5D6470),
    dark = false,
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

/** Couleurs du thème en cours (les écrans les lisent ici ; le lecteur plein écran reste noir quel que soit le thème). */
object NuitBleutee {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.background
    val Panel: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.panel
    val Selected: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.selected
    val Focus: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.focus
    val FocusOutline: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.focusOutline
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent
    val Text: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.text
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textSecondary
}

private fun phoneColors(p: AppPalette) = if (p.dark) {
    darkColorScheme(
        primary = p.accent, onPrimary = Color.White, primaryContainer = p.selected, onPrimaryContainer = p.text,
        secondary = p.focusOutline, onSecondary = p.background, secondaryContainer = p.selected, onSecondaryContainer = p.text,
        background = p.background, onBackground = p.text, surface = p.background, onSurface = p.text,
        surfaceVariant = p.panel, onSurfaceVariant = p.textSecondary, surfaceContainer = p.panel, surfaceContainerHigh = p.selected,
        surfaceContainerHighest = p.selected, surfaceContainerLow = p.panel, outline = p.focusOutline,
    )
} else {
    lightColorScheme(
        primary = p.accent, onPrimary = Color.White, primaryContainer = p.selected, onPrimaryContainer = p.text,
        secondary = p.focusOutline, onSecondary = Color.White, secondaryContainer = p.selected, onSecondaryContainer = p.text,
        background = p.background, onBackground = p.text, surface = p.background, onSurface = p.text,
        surfaceVariant = p.panel, onSurfaceVariant = p.textSecondary, surfaceContainer = p.panel, surfaceContainerHigh = p.selected,
        surfaceContainerHighest = p.selected, surfaceContainerLow = p.panel, outline = p.focusOutline,
    )
}

private fun tvColors(p: AppPalette) = if (p.dark) {
    androidx.tv.material3.darkColorScheme(
        primary = p.accent, onPrimary = Color.White, secondaryContainer = p.selected, onSecondaryContainer = p.text,
        background = p.background, onBackground = p.text, surface = p.panel, onSurface = p.text,
        surfaceVariant = p.selected, onSurfaceVariant = p.textSecondary, inverseSurface = p.focus, inverseOnSurface = p.text,
        border = p.focusOutline,
    )
} else {
    androidx.tv.material3.lightColorScheme(
        primary = p.accent, onPrimary = Color.White, secondaryContainer = p.selected, onSecondaryContainer = p.text,
        background = p.background, onBackground = p.text, surface = p.panel, onSurface = p.text,
        surfaceVariant = p.selected, onSurfaceVariant = p.textSecondary, inverseSurface = p.focus, inverseOnSurface = p.text,
        border = p.focusOutline,
    )
}

/**
 * Thème des écrans téléphone (Material 3). Couleur de texte par défaut fixée : MaterialTheme ne la fixe pas (seule
 * une Surface le fait), et tout texte posé directement sur le fond prendrait une couleur illisible.
 */
@Composable
fun ImprovedTvTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = phoneColors(palette)) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides palette.text, content = content)
        }
    }
}

/** Thème des écrans télé (Compose for TV) ; le thème Material 3 reste disponible pour les éléments communs. */
@Composable
fun ImprovedTvTvTheme(dark: Boolean = true, content: @Composable () -> Unit) = ImprovedTvTheme(dark) {
    val palette = LocalPalette.current
    androidx.tv.material3.MaterialTheme(colorScheme = tvColors(palette)) {
        CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides palette.text, content = content)
    }
}

/** Réglages > Apparence. */
enum class ThemeMode(val label: String) {
    SYSTEM("Système"),
    LIGHT("Clair"),
    DARK("Sombre"),
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
}

/** Où le choix est gardé : lu tout de suite au lancement (pas de flash d'un thème à l'autre). */
interface AppearanceStore {
    fun read(): String?
    fun write(value: String)
}

class InMemoryAppearanceStore : AppearanceStore {
    @Volatile private var value: String? = null
    override fun read(): String? = value
    override fun write(value: String) {
        this.value = value
    }
}

/** Préférences Android (petit fichier, lecture immédiate) : le thème est connu avant le premier écran. */
class SharedPrefsAppearanceStore(context: Context) : AppearanceStore {
    private val prefs = context.getSharedPreferences("improvedtv_ui", Context.MODE_PRIVATE)
    override fun read(): String? = prefs.getString(KEY, null)
    override fun write(value: String) {
        prefs.edit().putString(KEY, value).apply()
    }

    private companion object {
        const val KEY = "theme"
    }
}

/** Thème choisi : Système par défaut. */
class AppearanceSettings(private val store: AppearanceStore) {
    private val _mode = MutableStateFlow(store.read()?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } } ?: ThemeMode.SYSTEM)
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    fun set(mode: ThemeMode) {
        _mode.value = mode
        store.write(mode.name)
    }
}

/**
 * Boutons de la télé : par défaut, un bouton sélectionné devient clair et son icône reste claire (invisible, retour
 * de l'émulateur Google TV du 19/12). Ici, l'icône prend la couleur du fond quand le bouton est sélectionné.
 */
object TvButtons {
    @Composable
    fun colors() = androidx.tv.material3.ButtonDefaults.colors(
        focusedContainerColor = androidx.tv.material3.MaterialTheme.colorScheme.onSurface,
        focusedContentColor = androidx.tv.material3.MaterialTheme.colorScheme.surface,
    )

    @Composable
    fun iconColors() = androidx.tv.material3.IconButtonDefaults.colors(
        focusedContainerColor = androidx.tv.material3.MaterialTheme.colorScheme.onSurface,
        focusedContentColor = androidx.tv.material3.MaterialTheme.colorScheme.surface,
    )
}
