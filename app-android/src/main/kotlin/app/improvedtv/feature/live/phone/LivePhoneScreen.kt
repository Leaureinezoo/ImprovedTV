package app.improvedtv.feature.live.phone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import app.improvedtv.core.sync.SyncState
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * Accueil téléphone : le direct, dans la dernière catégorie utilisée, favoris en tête. Onglets Films et Séries
 * (plan 1c-2). Tirer vers le bas recharge la playlist. Un appui sur une chaîne lance le plein écran.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LivePhoneScreen(
    vm: LiveViewModel,
    syncState: StateFlow<SyncState>,
    nowEpochSeconds: () -> Long,
    onPlay: (ChannelRow) -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    onOpenSettings: () -> Unit,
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
        if (tab != 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Bientôt", color = NuitBleutee.TextSecondary) }
            return@Column
        }
        LiveList(vm, syncState, nowEpochSeconds, onPlay, onRefresh)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveList(
    vm: LiveViewModel,
    syncState: StateFlow<SyncState>,
    nowEpochSeconds: () -> Long,
    onPlay: (ChannelRow) -> Unit,
    onRefresh: () -> Unit,
) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val sync by syncState.collectAsStateWithLifecycle()
    // Les barres de progression avancent sans recharger la liste.
    var now by remember { mutableLongStateOf(nowEpochSeconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = nowEpochSeconds()
        }
    }
    CategorySelector(categories, selected, vm::select, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    if (sync is SyncState.Failed) {
        Text("Rechargement incomplet : ${(sync as SyncState.Failed).reason}", color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
    }
    // Le rechargement demandé ici s'affiche en plein écran (ReloadScreen) : pas d'indicateur qui reste affiché.
    PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        if (selected is LiveCategory.ToSort) {
            ToSortList(vm)
        } else {
            val channels = vm.channels.collectAsLazyPagingItems()
            LazyColumn(Modifier.fillMaxSize()) {
                items(channels.itemCount, key = channels.itemKey { it.item.id }) { index ->
                    channels[index]?.let { row -> ChannelRowPhone(row, now, onClick = { onPlay(row) }, onLongClick = { vm.toggleFavorite(row.item.id) }) }
                }
            }
        }
    }
}

/** « À trier » : catégories non reconnues, regardables avant toute décision, avec Montrer / Cacher. */
@Composable
private fun ToSortList(vm: LiveViewModel) {
    val toSort by vm.toSortCategories.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text("Langue non reconnue : ouvre une catégorie pour la regarder, puis montre-la ou cache-la.",
                color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
        }
        items(toSort, key = { it.id }) { category ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.select(LiveCategory.Normal(category)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(category.name, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.decide(category.id, true) }) { Text("Montrer") }
                OutlinedButton(onClick = { vm.decide(category.id, false) }) { Text("Cacher") }
            }
        }
    }
}
