package app.improvedtv.feature.live.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.player.PlayerController
import app.improvedtv.player.PlayerSettings
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.launch

/**
 * Direct sur télé, version C (spec 1c) : catégories, chaînes, fiche de la chaîne avec aperçu. Un seul flux à la fois ;
 * le premier OK lance l'aperçu et place le focus sur la vidéo, le second passe en plein écran sans rouvrir le flux.
 */
@Composable
fun LiveTvScreen(
    vm: LiveViewModel,
    player: PlayerController,
    settings: PlayerSettings,
    onOpenFullscreen: (ChannelRow) -> Unit,
    onOpenSettings: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val nowPlaying by player.nowPlaying.collectAsStateWithLifecycle()
    var state by remember { mutableStateOf(LiveTvState(TvFocus.CHANNELS, null, nowPlaying?.itemId)) }
    var highlightedRow by remember { mutableStateOf<ChannelRow?>(null) }
    var previewRow by remember { mutableStateOf<ChannelRow?>(null) }
    val scope = rememberCoroutineScope()
    val categoriesFocus = remember { FocusRequester() }
    val channelsFocus = remember { FocusRequester() }
    val videoFocus = remember { FocusRequester() }
    val buttonsFocus = remember { FocusRequester() }

    fun focus(target: TvFocus) {
        runCatching {
            when (target) {
                TvFocus.CATEGORIES -> categoriesFocus.requestFocus()
                TvFocus.CHANNELS -> channelsFocus.requestFocus()
                TvFocus.SHEET_VIDEO -> videoFocus.requestFocus()
                TvFocus.SHEET_BUTTONS -> buttonsFocus.requestFocus()
            }
        }
    }

    fun perform(action: TvAction) {
        when (action) {
            is TvAction.StartPreview -> {
                val row = highlightedRow?.takeIf { it.item.id == action.itemId } ?: return
                scope.launch {
                    val item = vm.nowPlaying(row) ?: return@launch onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
                    player.play(item)
                    previewRow = row
                }
            }
            is TvAction.OpenFullscreen -> {
                val row = (previewRow?.takeIf { it.item.id == action.itemId } ?: highlightedRow?.takeIf { it.item.id == action.itemId }) ?: return
                scope.launch {
                    val item = vm.nowPlaying(row) ?: return@launch onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
                    player.play(item) // même chaîne que l'aperçu : rien n'est rouvert
                    previewRow = row
                    onOpenFullscreen(row)
                }
            }
            TvAction.None -> Unit
        }
    }

    LaunchedEffect(Unit) { focus(TvFocus.CHANNELS) }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp).onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val key = TvKey.of(event.key.nativeKeyCode) ?: return@onPreviewKeyEvent false
            val transition = LiveTvKeys.reduce(state.copy(previewEnabled = prefs.previewEnabled), key)
            if (!transition.handled) return@onPreviewKeyEvent false
            val focusChanged = transition.state.focus != state.focus
            state = transition.state
            perform(transition.action)
            if (focusChanged) focus(transition.state.focus)
            true
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Direct", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("   Films · Séries : bientôt", color = NuitBleutee.TextSecondary, modifier = Modifier.weight(1f))
            IconButton(onClick = onOpenSettings) { Icon(AppIcons.Settings, contentDescription = "Réglages") }
        }
        Row(Modifier.fillMaxSize().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CategoryColumn(
                categories, selected, vm::select, categoriesFocus,
                Modifier.weight(0.24f).fillMaxHeight().onFocusChanged { if (it.hasFocus) state = state.copy(focus = TvFocus.CATEGORIES) },
            )
            ChannelColumn(
                vm, state.previewing, channelsFocus,
                onHighlight = { row ->
                    highlightedRow = row
                    state = state.copy(highlighted = row.item.id)
                },
                modifier = Modifier.weight(0.38f).fillMaxHeight().onFocusChanged { if (it.hasFocus) state = state.copy(focus = TvFocus.CHANNELS) },
            )
            Box(Modifier.weight(0.38f).fillMaxHeight().background(NuitBleutee.Panel)) {
                ChannelSheet(
                    vm = vm,
                    player = player,
                    highlighted = highlightedRow,
                    previewing = state.previewing.takeIf { nowPlaying != null },
                    aspect = prefs.aspect,
                    videoFocus = videoFocus,
                    buttonsFocus = buttonsFocus,
                    onOpenFullscreen = { state.previewing?.let { perform(TvAction.OpenFullscreen(it)) } },
                    onToggleFavorite = { row ->
                        vm.toggleFavorite(row.item.id)
                        highlightedRow = row.copy(isFavorite = !row.isFavorite)
                    },
                    modifier = Modifier.onFocusChanged { if (it.hasFocus && state.focus != TvFocus.SHEET_BUTTONS && state.focus != TvFocus.SHEET_VIDEO) state = state.copy(focus = TvFocus.SHEET_BUTTONS) },
                )
            }
        }
    }
}
