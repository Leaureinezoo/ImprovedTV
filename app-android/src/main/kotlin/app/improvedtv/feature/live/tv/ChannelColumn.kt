package app.improvedtv.feature.live.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.feature.live.phone.QualityBadge
import app.improvedtv.ui.ChannelLogo
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

/**
 * Colonne du milieu : chaînes de la catégorie (clé stable : le focus reste sur la même chaîne quand les lignes
 * « en ce moment » se mettent à jour).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ChannelColumn(
    vm: LiveViewModel,
    previewing: Long?,
    focusRequester: FocusRequester,
    onHighlight: (ChannelRow) -> Unit,
    onChannelClick: (ChannelRow) -> Unit,
    takeInitialFocus: Boolean,
    onInitialFocusTaken: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected by vm.selected.collectAsStateWithLifecycle()
    val listModifier = modifier.focusRequester(focusRequester).focusRestorer()
    val channels = vm.channels.collectAsLazyPagingItems()
    // Focus initial (ouverture de l'app) : seulement une fois les premières chaînes affichées, sinon il ne va nulle part.
    val firstId = if (channels.itemCount > 0) channels.peek(0)?.item?.id else null
    LaunchedEffect(firstId, takeInitialFocus) {
        if (firstId != null && takeInitialFocus) {
            runCatching { focusRequester.requestFocus() }
            onInitialFocusTaken()
        }
    }
    LazyColumn(listModifier, contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(channels.itemCount, key = channels.itemKey { it.item.id }) { index ->
            val row = channels[index] ?: return@items
            ListItem(
                selected = row.item.id == previewing,
                onClick = { onChannelClick(row) },
                headlineContent = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(row.name.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        row.name.quality?.let { QualityBadge(it) }
                    }
                },
                supportingContent = row.now?.let { now -> { Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                leadingContent = { ChannelLogo(row.item.imageUrl, row.name.title, 40.dp) },
                // À droite : le favori, et « En cours » pour la chaîne en aperçu (comme sur l'Apple TV).
                trailingContent = if (row.isFavorite || row.item.id == previewing) {
                    {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (row.isFavorite) Icon(AppIcons.Star, contentDescription = "Favori")
                            if (row.item.id == previewing) {
                                Text("En cours", color = NuitBleutee.Accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier.onFocusChanged { if (it.isFocused) onHighlight(row) },
            )
        }
    }
}

