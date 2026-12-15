package app.improvedtv.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Écran du téléphone (retour du Pixel, 15/12) : le haut et les côtés évitent l'heure et les découpes ; le bas reste
 * libre, les listes défilent jusqu'au bord sous la barre de gestes (avec [bottomBarPadding] pour que la dernière ligne
 * reste atteignable). Le clavier remonte l'écran.
 */
@Composable
fun Modifier.phoneScreenPadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).imePadding()

/** Marge du bas d'une liste : la hauteur de la barre de gestes, plus [extra]. */
@Composable
fun bottomBarPadding(extra: Dp = 0.dp): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + extra

/** Marges d'une liste qui défile sous la barre de gestes. */
@Composable
fun listPadding(horizontal: Dp = 0.dp, top: Dp = 0.dp, bottomExtra: Dp = 0.dp): PaddingValues =
    PaddingValues(start = horizontal, end = horizontal, top = top, bottom = bottomBarPadding(bottomExtra))
