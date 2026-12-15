package app.improvedtv.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.improvedtv.core.sync.SyncState
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.feature.live.phone.LivePhoneScreen
import app.improvedtv.feature.vod.PosterRow
import app.improvedtv.feature.vod.VodViewModel
import app.improvedtv.feature.vod.phone.VodPhoneScreen
import app.improvedtv.player.NowPlaying
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.flow.StateFlow

/** Accueil téléphone : en-tête (titre, loupe, engrenage) et onglets Direct, Films, Séries (spec 1c). */
@Composable
fun PhoneHome(
    live: LiveViewModel,
    movies: VodViewModel,
    series: VodViewModel,
    syncState: StateFlow<SyncState>,
    nowEpochSeconds: () -> Long,
    onPlayChannel: (ChannelRow) -> Unit,
    onPlayVod: (NowPlaying) -> Unit,
    onOpenSeries: (PosterRow) -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ImprovedTV", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = onSearch) { Icon(AppIcons.Search, contentDescription = "Rechercher") }
            IconButton(onClick = onOpenSettings) { Icon(AppIcons.Settings, contentDescription = "Réglages") }
        }
        PrimaryTabRow(selectedTabIndex = tab, containerColor = NuitBleutee.Background) {
            listOf("Direct", "Films", "Séries").forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        when (tab) {
            0 -> LivePhoneScreen(live, syncState, nowEpochSeconds, onPlayChannel, onRefresh)
            1 -> VodPhoneScreen(movies, onPlayVod, onOpenSeries, onMessage)
            else -> VodPhoneScreen(series, onPlayVod, onOpenSeries, onMessage)
        }
    }
}
