package app.improvedtv.player.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.Text
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.TvButtons

/** Icône de la rangée du lecteur ; [enabled] faux pour une icône pas encore utilisable. */
data class PlayerActionItem(val icon: ImageVector, val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

/** Rangée d'icônes du plein écran ; le nom de l'icône sélectionnée s'affiche au-dessus (spec 1c). */
@Composable
fun ActionRow(items: List<PlayerActionItem>, modifier: Modifier = Modifier) {
    var focusedLabel by remember { mutableStateOf(items.first().label) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Text(focusedLabel, color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { index, item ->
                Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = item.onClick,
                        enabled = item.enabled,
                        colors = TvButtons.iconColors(),
                        modifier = Modifier.then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                            .onFocusChanged { if (it.isFocused) focusedLabel = item.label },
                    ) { Icon(item.icon, contentDescription = item.label) }
                }
            }
        }
    }
}

internal fun liveActions(
    isFavorite: Boolean,
    onProgramme: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onFavorite: () -> Unit,
    onOptions: () -> Unit,
) = listOf(
    // Même ordre que l'Apple TV (audio et sous-titres, favori, programme) ; plus de liste des chaînes (retours du 18/12).
    PlayerActionItem(AppIcons.Audio, "Audio", onClick = onAudio),
    PlayerActionItem(AppIcons.Subtitles, "Sous-titres", onClick = onSubtitles),
    PlayerActionItem(if (isFavorite) AppIcons.Star else AppIcons.StarBorder, if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris", onClick = onFavorite),
    PlayerActionItem(AppIcons.Guide, "Programme TV", onClick = onProgramme),
    PlayerActionItem(AppIcons.Settings, "Options", onClick = onOptions),
)
