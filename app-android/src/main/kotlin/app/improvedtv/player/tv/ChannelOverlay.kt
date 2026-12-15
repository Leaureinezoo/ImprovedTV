package app.improvedtv.player.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.Text
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.feature.live.phone.label
import app.improvedtv.ui.ChannelLogo
import app.improvedtv.ui.theme.AppIcons

/** Liste des chaînes par-dessus l'image (OK) ; gauche / droite changent de catégorie ; OK sur une chaîne la lance. */
@Composable
fun ChannelOverlay(vm: LiveViewModel, playingId: Long?, onPick: (ChannelRow) -> Unit, modifier: Modifier = Modifier) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val channels = vm.channels.collectAsLazyPagingItems()
    val focus = remember { FocusRequester() }
    // Focus demandé une fois la nouvelle liste affichée (pas sur l'ancienne, qui va disparaître).
    val firstId = if (channels.itemCount > 0) channels.peek(0)?.item?.id else null
    LaunchedEffect(firstId) { if (firstId != null) runCatching { focus.requestFocus() } }
    fun shift(step: Int) {
        val browsable = categories.filter { it !is LiveCategory.ToSort }
        if (browsable.isEmpty()) return
        val index = browsable.indexOf(selected).coerceAtLeast(0)
        vm.select(browsable[(index + step).mod(browsable.size)])
    }
    Column(
        modifier.width(420.dp).fillMaxHeight().background(Color(0xE60F1115)).padding(16.dp).onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> { shift(-1); true }
                Key.DirectionRight -> { shift(+1); true }
                else -> false
            }
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Previous, contentDescription = null)
            Text(selected?.label() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            Icon(AppIcons.Next, contentDescription = null)
        }
        LazyColumn(Modifier.focusRequester(focus), contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(channels.itemCount, key = channels.itemKey { it.item.id }) { index ->
                val row = channels[index] ?: return@items
                ListItem(
                    selected = row.item.id == playingId,
                    onClick = { onPick(row) },
                    headlineContent = { Text(row.name.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = row.now?.let { now -> { Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    leadingContent = { ChannelLogo(row.item.imageUrl, row.name.title, 36.dp) },
                )
            }
        }
    }
}
