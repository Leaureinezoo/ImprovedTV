package app.improvedtv.probe

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.improvedtv.core.xtream.OutputFormat

/** Ouvre le lecteur : URL, titre, direct ou non. */
typealias PlayAction = (url: String, title: String, isLive: Boolean) -> Unit

@Composable
fun CatalogScreen(vm: ProbeViewModel, onPlay: PlayAction, modifier: Modifier = Modifier) {
    var tab by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("") }

    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(vm.status)
        if (vm.catalogStats.isNotEmpty()) Text(vm.catalogStats, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::reloadCatalog, enabled = !vm.busy) { Text("Recharger") }
            FilterChip(
                selected = vm.liveFormat == OutputFormat.TS,
                onClick = { vm.liveFormat = OutputFormat.TS },
                label = { Text("Direct en TS") },
            )
            FilterChip(
                selected = vm.liveFormat == OutputFormat.M3U8,
                onClick = { vm.liveFormat = OutputFormat.M3U8 },
                label = { Text("Direct en M3U8") },
            )
        }
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Direct (${vm.live.size})") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Films (${vm.vod.size})") })
        }
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            label = { Text("Filtrer par nom") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val needle = filter.trim()
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (tab == 0) {
                val rows = vm.live.filter { needle.isEmpty() || it.name.contains(needle, ignoreCase = true) }
                items(rows, key = { "l${it.streamId}" }) { channel ->
                    CatalogRow(channel.name, if (channel.hasArchive) "rattrapage" else "") {
                        vm.liveUrl(channel)?.let { onPlay(it, channel.name, true) }
                    }
                }
            } else {
                val rows = vm.vod.filter { needle.isEmpty() || it.name.contains(needle, ignoreCase = true) }
                items(rows, key = { "v${it.streamId}" }) { item ->
                    CatalogRow(item.name, item.containerExtension ?: "?") {
                        vm.vodUrl(item)?.let { onPlay(it, item.name, false) }
                    }
                }
            }
        }
    }
}

/** Ligne navigable à la télécommande : cadre visible quand elle a le focus. */
@Composable
private fun CatalogRow(title: String, detail: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .border(2.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Text(detail, style = MaterialTheme.typography.bodySmall)
    }
}
