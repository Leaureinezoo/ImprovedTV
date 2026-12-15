package app.improvedtv.feature.vod

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.player.NowPlaying
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.listPadding
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Fiche d'un film (révision 1c du 15/12, mise en page B), téléphone et télé : affiche et infos, « Lecture » ou
 * « Reprendre à … » et « Depuis le début », favori, avancement, résumé, acteurs. Sur télé, le focus part du bouton
 * principal. Un échec des infos du fournisseur n'empêche pas la lecture.
 */
@Composable
fun MovieScreen(vm: MovieViewModel, television: Boolean, onPlay: (NowPlaying) -> Unit, onBack: () -> Unit, onMessage: (String) -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val row = vm.row
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val primary = remember { FocusRequester() }
    val resume = ui.resume?.takeIf { !it.finished && it.positionMs > 0 }
    val details = ui.details

    fun play(fromStart: Boolean) {
        scope.launch { vm.nowPlaying(fromStart)?.let(onPlay) ?: onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.") }
    }

    if (television) {
        LaunchedEffect(Unit) {
            withFrameNanos {}
            runCatching { primary.requestFocus() }
        }
    }

    TitledScreen("", onBack) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = listPadding(horizontal = if (television) 48.dp else 16.dp, bottomExtra = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                DetailsHeader(
                    posterUrl = details?.posterUrl ?: row.item.imageUrl,
                    title = row.name.title,
                    quality = row.name.quality,
                    infoLine = listOfNotNull(details?.year?.toString(), details?.durationMinutes?.let(::formatMinutes)).joinToString(" · ").ifEmpty { null },
                    genre = details?.genre,
                    rating = details?.rating,
                    posterWidth = if (television) 180.dp else 110.dp,
                )
            }
            item {
                Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { play(fromStart = false) },
                            modifier = Modifier.weight(1f).height(48.dp).focusRequester(primary).focusRing(RoundedCornerShape(24.dp)),
                        ) {
                            Icon(AppIcons.Play, contentDescription = null)
                            Text(if (resume != null) "Reprendre à ${formatPlaybackTime(resume.positionMs)}" else "Lecture", Modifier.padding(start = 8.dp))
                        }
                        FilledTonalIconButton(onClick = vm::toggleFavorite, modifier = Modifier.size(48.dp).focusRing(CircleShape)) {
                            Icon(
                                if (ui.favorite) AppIcons.Star else AppIcons.StarBorder,
                                contentDescription = if (ui.favorite) "Retirer des favoris" else "Ajouter aux favoris",
                            )
                        }
                    }
                    if (resume != null) {
                        FilledTonalButton(
                            onClick = { play(fromStart = true) },
                            modifier = Modifier.fillMaxWidth().height(48.dp).focusRing(RoundedCornerShape(24.dp)),
                        ) {
                            Icon(AppIcons.Replay, contentDescription = null)
                            Text("Depuis le début", Modifier.padding(start = 8.dp))
                        }
                        LinearProgressIndicator(
                            progress = { resume.fraction },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = NuitBleutee.Accent, trackColor = NuitBleutee.Selected, strokeCap = StrokeCap.Round, drawStopIndicator = {},
                        )
                        remainingLabel(resume.positionMs, resume.durationMs)?.let { Text(it, color = NuitBleutee.TextSecondary) }
                    }
                }
            }
            details?.plot?.let { plot -> item { Synopsis(plot) } }
            item { People(details?.cast, details?.director) }
        }
    }
}
