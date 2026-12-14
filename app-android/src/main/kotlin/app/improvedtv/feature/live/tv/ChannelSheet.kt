package app.improvedtv.feature.live.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.improvedtv.core.epg.NowNext
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.player.AspectMode
import app.improvedtv.player.PlayerController
import app.improvedtv.player.VideoSurface
import app.improvedtv.player.ViewMode
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val hourFormat = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

fun hour(epochSeconds: Long): String = hourFormat.format(Instant.ofEpochSecond(epochSeconds))

/**
 * Colonne de droite : aperçu vidéo (focusable : OK = plein écran), programme en cours et suivant de la chaîne
 * surlignée, puis les boutons de la fiche (Favori ; Programme TV au plan 1c-2). Conçue pour accueillir d'autres boutons.
 */
@Composable
fun ChannelSheet(
    vm: LiveViewModel,
    player: PlayerController,
    highlighted: ChannelRow?,
    previewing: Long?,
    aspect: AspectMode,
    videoFocus: FocusRequester,
    buttonsFocus: FocusRequester,
    onOpenFullscreen: () -> Unit,
    onToggleFavorite: (ChannelRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    var programme by remember { mutableStateOf<NowNext?>(null) }
    LaunchedEffect(highlighted?.item?.id) { programme = highlighted?.let { vm.nowNext(it) } }
    Column(modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            onClick = onOpenFullscreen,
            enabled = previewing != null,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, NuitBleutee.FocusOutline))),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Black, focusedContainerColor = Color.Black),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).focusRequester(videoFocus).testTag("preview"),
        ) {
            Box(Modifier.fillMaxSize().padding(3.dp), contentAlignment = Alignment.Center) {
                if (previewing != null) {
                    VideoSurface(player, ViewMode.PREVIEW, aspect, Modifier.fillMaxSize())
                } else {
                    Text("OK sur une chaîne pour l'aperçu", color = NuitBleutee.TextSecondary)
                }
            }
        }
        highlighted?.let { row ->
            Text(row.name.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            programme?.now?.let { now ->
                Text("${hour(now.startEpochSeconds)} – ${hour(now.stopEpochSeconds)} · ${now.title}")
            }
            programme?.next?.let { next -> Text("Ensuite · ${hour(next.startEpochSeconds)} ${next.title}", color = NuitBleutee.TextSecondary) }
            Row(Modifier.focusRequester(buttonsFocus), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onToggleFavorite(row) }) {
                    Icon(if (row.isFavorite) AppIcons.Star else AppIcons.StarBorder, contentDescription = null)
                    Text(if (row.isFavorite) "Retirer des favoris" else "Favori", Modifier.padding(start = 8.dp))
                }
                Button(onClick = {}, enabled = false) {
                    Icon(AppIcons.Guide, contentDescription = null)
                    Text("Programme TV", Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}
