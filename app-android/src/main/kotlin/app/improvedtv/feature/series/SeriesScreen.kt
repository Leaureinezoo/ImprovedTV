package app.improvedtv.feature.series

import app.improvedtv.ui.listPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.model.Episode
import app.improvedtv.core.userdata.ResumePoint
import app.improvedtv.feature.vod.ResumeDialog
import app.improvedtv.player.NowPlaying
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Écran d'une série (téléphone et télé) : bouton « Reprendre S1 E3 », saisons en onglets, épisodes avec leur
 * avancement. Un épisode entamé demande « Reprendre à … / Depuis le début ».
 */
@Composable
fun SeriesScreen(vm: SeriesViewModel, title: String, onPlay: (NowPlaying) -> Unit, onBack: () -> Unit, onMessage: (String) -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var asking by remember { mutableStateOf<Pair<Episode, ResumePoint>?>(null) }

    fun play(episode: Episode, fromStart: Boolean) {
        scope.launch { vm.nowPlaying(episode, fromStart)?.let(onPlay) ?: onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.") }
    }

    fun open(episode: Episode, progress: ResumePoint?) {
        if (progress != null && !progress.finished && progress.positionMs > 0) asking = episode to progress else play(episode, fromStart = true)
    }

    TitledScreen(title, onBack) {
        when (val s = ui) {
            SeriesUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = NuitBleutee.Accent) }
            is SeriesUi.Failed -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(s.message)
                Button(onClick = vm::retry) { Text("Réessayer") }
            }
            is SeriesUi.Loaded -> Column(Modifier.fillMaxSize()) {
                s.next?.let { next ->
                    Button(onClick = { play(next, fromStart = true) }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Icon(AppIcons.Play, contentDescription = null)
                        Text("Épisode suivant S${next.season} E${next.number} · ${next.title}", Modifier.padding(start = 8.dp))
                    }
                }
                s.resume?.let { resume ->
                    vm.episodeOf(resume)?.let { episode ->
                        Button(onClick = { play(episode, fromStart = false) }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Icon(AppIcons.Play, contentDescription = null)
                            Text("Reprendre S${episode.season} E${episode.number} · ${episode.title}", Modifier.padding(start = 8.dp))
                        }
                    }
                }
                val selectedIndex = s.seasons.indexOfFirst { it.first == s.selectedSeason }.coerceAtLeast(0)
                if (s.seasons.size > 1) {
                    ScrollableTabRow(selectedTabIndex = selectedIndex, containerColor = NuitBleutee.Background, edgePadding = 16.dp) {
                        s.seasons.forEachIndexed { index, (season, _) ->
                            Tab(selected = index == selectedIndex, onClick = { vm.selectSeason(season) }, text = { Text(if (season == 0) "Épisodes" else "Saison $season") })
                        }
                    }
                }
                val episodes = s.seasons.getOrNull(selectedIndex)?.second.orEmpty()
                LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding()) {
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
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("E${episode.number} · ${episode.title.ifBlank { "Épisode ${episode.number}" }}", style = MaterialTheme.typography.bodyLarge)
            progress?.takeIf { !it.finished && it.positionMs > 0 }?.let {
                LinearProgressIndicator(
                    progress = { it.fraction },
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth(0.6f).height(3.dp),
                    color = NuitBleutee.Accent, trackColor = Color(0xFF2A2F39), strokeCap = StrokeCap.Round, drawStopIndicator = {},
                )
            }
        }
        if (progress?.finished == true) Icon(AppIcons.Check, contentDescription = "Vu", tint = NuitBleutee.Accent, modifier = Modifier.size(20.dp))
    }
}
