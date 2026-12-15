package app.improvedtv.feature.series

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.model.Episode
import app.improvedtv.core.userdata.ResumePoint
import app.improvedtv.feature.vod.DetailsHeader
import app.improvedtv.feature.vod.People
import app.improvedtv.feature.vod.PosterRow
import app.improvedtv.feature.vod.ResumeDialog
import app.improvedtv.feature.vod.Synopsis
import app.improvedtv.feature.vod.focusRing
import app.improvedtv.feature.vod.formatMinutes
import app.improvedtv.feature.vod.remainingLabel
import app.improvedtv.player.NowPlaying
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.listPadding
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Fiche d'une série (révision 1c du 15/12, mise en page B), téléphone et télé : affiche et infos ; bouton principal
 * « Reprendre S1 E3 », « Épisode suivant S1 E4 » ou « Regarder S1 E1 » ; favori ; résumé ; saisons en pastilles ;
 * épisodes avec image, durée ou temps restant, coche si vu. Un épisode entamé demande « Reprendre à … / Depuis le début ».
 */
@Composable
fun SeriesScreen(
    vm: SeriesViewModel,
    row: PosterRow,
    television: Boolean,
    onPlay: (NowPlaying) -> Unit,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var asking by remember { mutableStateOf<Pair<Episode, ResumePoint>?>(null) }
    val primary = remember { FocusRequester() }

    fun play(episode: Episode, fromStart: Boolean) {
        scope.launch { vm.nowPlaying(episode, fromStart)?.let(onPlay) ?: onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.") }
    }

    fun open(episode: Episode, progress: ResumePoint?) {
        if (progress != null && !progress.finished && progress.positionMs > 0) asking = episode to progress else play(episode, fromStart = true)
    }

    TitledScreen("", onBack) {
        when (val s = ui) {
            SeriesUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = NuitBleutee.Accent) }
            is SeriesUi.Failed -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(s.message)
                Button(onClick = vm::retry) { Text("Réessayer") }
            }
            is SeriesUi.Loaded -> {
                if (television) {
                    LaunchedEffect(Unit) {
                        withFrameNanos {}
                        runCatching { primary.requestFocus() }
                    }
                }
                val details = s.details
                val selectedIndex = s.seasons.indexOfFirst { it.first == s.selectedSeason }.coerceAtLeast(0)
                val episodes = s.seasons.getOrNull(selectedIndex)?.second.orEmpty()
                val first = s.seasons.firstOrNull()?.second?.firstOrNull()
                val resumeEpisode = s.resume?.let(vm::episodeOf)
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = listPadding(horizontal = if (television) 48.dp else 16.dp, bottomExtra = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        DetailsHeader(
                            posterUrl = details.posterUrl ?: row.item.imageUrl,
                            title = row.name.title,
                            quality = row.name.quality,
                            infoLine = listOfNotNull(
                                details.year?.toString(),
                                s.seasons.size.takeIf { it > 0 }?.let { if (it == 1) "1 saison" else "$it saisons" },
                            ).joinToString(" · ").ifEmpty { null },
                            genre = details.genre,
                            rating = details.rating,
                            posterWidth = if (television) 180.dp else 110.dp,
                        )
                    }
                    item {
                        Row(Modifier.widthIn(max = 560.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val (label, target, fromStart) = when {
                                resumeEpisode != null -> Triple("Reprendre S${resumeEpisode.season} E${resumeEpisode.number}", resumeEpisode, false)
                                s.next != null -> Triple("Épisode suivant S${s.next.season} E${s.next.number}", s.next, true)
                                first != null -> Triple("Regarder S${first.season} E${first.number}", first, true)
                                else -> Triple(null, null, true)
                            }
                            if (label != null && target != null) {
                                Button(
                                    onClick = { play(target, fromStart) },
                                    modifier = Modifier.weight(1f).height(48.dp).focusRequester(primary).focusRing(RoundedCornerShape(24.dp)),
                                ) {
                                    Icon(AppIcons.Play, contentDescription = null)
                                    Text(label, Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            FilledTonalIconButton(onClick = vm::toggleFavorite, modifier = Modifier.size(48.dp).focusRing(CircleShape)) {
                                Icon(
                                    if (s.favorite) AppIcons.Star else AppIcons.StarBorder,
                                    contentDescription = if (s.favorite) "Retirer des favoris" else "Ajouter aux favoris",
                                )
                            }
                        }
                    }
                    details.plot?.let { plot -> item { Synopsis(plot) } }
                    item { People(details.cast, details.director) }
                    if (s.seasons.size > 1) {
                        item {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                s.seasons.forEachIndexed { index, (season, _) ->
                                    FilterChip(
                                        selected = index == selectedIndex,
                                        onClick = { vm.selectSeason(season) },
                                        label = { Text(if (season == 0) "Épisodes" else "Saison $season") },
                                        modifier = Modifier.focusRing(RoundedCornerShape(8.dp)),
                                    )
                                }
                            }
                        }
                    }
                    items(episodes, key = { it.id }) { episode ->
                        val progress = s.progress[episode.id]
                        EpisodeRow(episode, progress) { open(episode, progress) }
                    }
                }
            }
        }
    }
    asking?.let { (episode, resume) ->
        ResumeDialog(
            title = "S${episode.season} E${episode.number} · ${episode.title}",
            resume = resume,
            onResume = { asking = null; play(episode, fromStart = false) },
            onFromStart = { asking = null; play(episode, fromStart = true) },
            onDismiss = { asking = null },
        )
    }
}

@Composable
private fun EpisodeRow(episode: Episode, progress: ResumePoint?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val started = progress?.takeIf { !it.finished && it.positionMs > 0 }
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) NuitBleutee.Focus else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EpisodeThumb(episode, progress)
        Column(Modifier.weight(1f)) {
            Text("${episode.number}. ${episode.title.ifBlank { "Épisode ${episode.number}" }}", fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = started?.let { remainingLabel(it.positionMs, it.durationMs) } ?: episode.durationMinutes?.let(::formatMinutes)
            sub?.let { Text(it, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall) }
        }
        if (progress?.finished == true) Icon(AppIcons.Check, contentDescription = "Vu", tint = NuitBleutee.Accent, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun EpisodeThumb(episode: Episode, progress: ResumePoint?) {
    var failed by remember(episode.imageUrl) { mutableStateOf(episode.imageUrl.isNullOrBlank()) }
    Box(Modifier.size(104.dp, 58.dp).clip(RoundedCornerShape(6.dp)).background(NuitBleutee.Panel)) {
        if (!failed) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(episode.imageUrl).size(312, 174).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
        progress?.takeIf { it.positionMs > 0 }?.let {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(if (it.finished) 1f else it.fraction).height(3.dp).background(NuitBleutee.Accent))
        }
    }
}
