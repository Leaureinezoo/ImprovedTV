package app.improvedtv.feature.live.tv

import app.improvedtv.core.player.ViewMode
import app.improvedtv.core.player.AspectMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import app.improvedtv.player.PlayerController
import app.improvedtv.player.VideoSurface
import app.improvedtv.player.playbackMessage
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.TvButtons
import app.improvedtv.ui.theme.NuitBleutee
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val hourFormat = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

fun hour(epochSeconds: Long): String = hourFormat.format(Instant.ofEpochSecond(epochSeconds))

/**
 * Colonne de droite : aperçu vidéo (focusable : OK = plein écran), noms du programme en cours et suivant de la chaîne
 * surlignée, puis les boutons de la fiche en icônes, comme sur l'Apple TV : plein écran (si aperçu), programme TV,
 * favori. Conçue pour accueillir d'autres boutons.
 */
@Composable
fun ChannelSheet(
    vm: LiveViewModel,
    player: PlayerController,
    highlighted: ChannelRow?,
    previewing: Long?,
    videoFocus: FocusRequester,
    buttonsFocus: FocusRequester,
    onOpenFullscreen: () -> Unit,
    onToggleFavorite: (ChannelRow) -> Unit,
    onOpenProgramme: (ChannelRow) -> Unit,
    onVideoFocused: () -> Unit,
    onButtonsFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var programme by remember { mutableStateOf<NowNext?>(null) }
    LaunchedEffect(highlighted?.item?.id) { programme = highlighted?.let { vm.nowNext(it) } }
    Column(modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (previewing != null) {
            val error by player.error.collectAsStateWithLifecycle()
            Surface(
                onClick = onOpenFullscreen,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, NuitBleutee.FocusOutline))),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color.Black, focusedContainerColor = Color.Black),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).focusRequester(videoFocus).onFocusChanged { if (it.isFocused) onVideoFocused() }.testTag("preview"),
            ) {
                // Toujours « Ajusté » dans l'aperçu : une SurfaceView n'est pas rognée par Compose et déborderait sur les colonnes.
                Box(Modifier.fillMaxSize().padding(3.dp)) {
                    VideoSurface(player, ViewMode.PREVIEW, AspectMode.FIT, Modifier.fillMaxSize())
                    playbackMessage(error)?.let {
                        Text(
                            it,
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.align(Alignment.Center).padding(8.dp).background(Color(0xAA000000)).padding(8.dp),
                        )
                    }
                }
            }
        } else {
            // Pas d'aperçu : zone non focusable (le focus ne doit pas s'y perdre).
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Text("OK sur une chaîne pour l'aperçu", color = NuitBleutee.TextSecondary)
            }
        }
        highlighted?.let { row ->
            Text(row.name.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            programme?.now?.let { now ->
                Text("${hour(now.startEpochSeconds)} – ${hour(now.stopEpochSeconds)} · ${now.title}")
            }
            programme?.next?.let { next -> Text("Ensuite · ${hour(next.startEpochSeconds)} ${next.title}", color = NuitBleutee.TextSecondary) }
            // Défile si les boutons ne tiennent pas dans la colonne (« Retirer des favoris » est long) : aucun n'est écrasé.
            // Marges autour des boutons : un bouton sélectionné grossit sans être coupé sur les bords.
            Row(
                Modifier.focusRequester(buttonsFocus).onFocusChanged { if (it.hasFocus) onButtonsFocused() }
                    .horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (previewing == row.item.id) {
                    Button(onClick = onOpenFullscreen, colors = TvButtons.colors()) { Icon(AppIcons.Fullscreen, contentDescription = "Plein écran") }
                }
                Button(onClick = { onOpenProgramme(row) }, colors = TvButtons.colors()) { Icon(AppIcons.Guide, contentDescription = "Programme TV") }
                Button(onClick = { onToggleFavorite(row) }, colors = TvButtons.colors()) {
                    Icon(if (row.isFavorite) AppIcons.Star else AppIcons.StarBorder, contentDescription = if (row.isFavorite) "Retirer des favoris" else "Favori")
                }
            }
        }
    }
}
