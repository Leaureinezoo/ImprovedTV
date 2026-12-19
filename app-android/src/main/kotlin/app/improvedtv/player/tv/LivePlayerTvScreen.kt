package app.improvedtv.player.tv

import app.improvedtv.core.player.ViewMode
import app.improvedtv.core.player.PlayerSettings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.improvedtv.core.epg.NowNext
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.feature.live.tv.TvKey
import app.improvedtv.player.OptionsPanel
import app.improvedtv.player.PlayerController
import app.improvedtv.player.TrackKind
import app.improvedtv.player.TrackPicker
import app.improvedtv.player.VideoSurface
import app.improvedtv.player.playbackMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private enum class SidePanel { OPTIONS, AUDIO, TEXT }

/**
 * Plein écran du direct sur télé (spec 1c) : même flux que l'aperçu. Haut / bas zappent (bandeau 3 s), OK ouvre la
 * liste par-dessus l'image, droite ou Menu la rangée d'icônes, retour ferme ce qui est ouvert puis revient aux colonnes.
 */
@Composable
fun LivePlayerTvScreen(
    player: PlayerController,
    settings: PlayerSettings,
    vm: LiveViewModel,
    start: ChannelRow,
    nowEpochSeconds: () -> Long,
    onRowChange: (ChannelRow) -> Unit,
    onBack: () -> Unit,
    onOpenProgramme: (ChannelRow) -> Unit = {},
) {
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val error by player.error.collectAsStateWithLifecycle()
    var row by remember { mutableStateOf(start) }
    var overlay by remember { mutableStateOf(LiveOverlay.BANNER) }
    var panel by remember { mutableStateOf(SidePanel.OPTIONS) }
    var programme by remember { mutableStateOf<NowNext?>(null) }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val rootFocus = remember { FocusRequester() }

    LaunchedEffect(row.item.id) { programme = vm.nowNext(row) }
    LaunchedEffect(overlay, row.item.id) {
        if (overlay == LiveOverlay.NONE) runCatching { rootFocus.requestFocus() }
        if (overlay == LiveOverlay.BANNER || overlay == LiveOverlay.DETAILS) {
            runCatching { rootFocus.requestFocus() }
            delay(if (overlay == LiveOverlay.DETAILS) 15_000 else 5_000)
            overlay = LiveOverlay.NONE
        }
    }

    // Zaps traités l'un après l'autre, chacun à partir de la chaîne précédente : deux appuis rapides = deux chaînes plus loin.
    val zapLock = remember { Mutex() }
    fun zap(forward: Boolean) {
        scope.launch {
            zapLock.withLock {
                val next = vm.zap(row.item.id, forward) ?: return@withLock
                row = next
                onRowChange(next)
                vm.nowPlaying(next)?.let(player::play)
            }
        }
    }

    // Retour (retour prédictif d'Android) : ferme ce qui est ouvert, sinon revient aux trois colonnes.
    BackHandler {
        val transition = LivePlayerTvKeys.reduce(overlay, TvKey.BACK)
        overlay = transition.overlay
        if (transition.action == PlayerAction.Close) onBack()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("tvPlayer")
            .focusRequester(rootFocus).focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val key = TvKey.of(event.key.nativeKeyCode) ?: return@onPreviewKeyEvent false
                if (key == TvKey.BACK) return@onPreviewKeyEvent false // par le gestionnaire de retour d'Android
                val transition = LivePlayerTvKeys.reduce(overlay, key)
                if (!transition.handled) return@onPreviewKeyEvent false
                overlay = transition.overlay
                when (transition.action) {
                    PlayerAction.ZapNext -> zap(forward = true)
                    PlayerAction.ZapPrevious -> zap(forward = false)
                    PlayerAction.Close -> onBack()
                    PlayerAction.None -> Unit
                }
                true
            },
    ) {
        VideoSurface(player, ViewMode.FULLSCREEN, prefs.aspect, Modifier.fillMaxSize())
        playbackMessage(error)?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(24.dp).background(Color(0xAA000000)).padding(12.dp))
        }
        when (overlay) {
            LiveOverlay.NONE -> Unit
            LiveOverlay.BANNER -> ZapBanner(row, programme, nowEpochSeconds(), Modifier.align(Alignment.BottomCenter))
            LiveOverlay.DETAILS -> ZapBanner(row, programme, nowEpochSeconds(), Modifier.align(Alignment.BottomCenter), details = true)
            // Rangée d'icônes en haut de l'image (ouverte par « haut »), comme sur l'Apple TV.
            LiveOverlay.ACTIONS -> Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xE6000000), Color.Transparent)))
                    .padding(horizontal = 48.dp, vertical = 24.dp),
            ) {
                ActionRow(
                    liveActions(
                        isFavorite = row.isFavorite,
                        onProgramme = { onOpenProgramme(row) },
                        onAudio = { panel = SidePanel.AUDIO; overlay = LiveOverlay.OPTIONS },
                        onSubtitles = { panel = SidePanel.TEXT; overlay = LiveOverlay.OPTIONS },
                        onFavorite = {
                            vm.toggleFavorite(row.item.id)
                            row = row.copy(isFavorite = !row.isFavorite)
                        },
                        onOptions = { panel = SidePanel.OPTIONS; overlay = LiveOverlay.OPTIONS },
                    ),
                )
            }
            LiveOverlay.OPTIONS -> Box(
                Modifier.align(Alignment.CenterEnd).width(480.dp).fillMaxHeight().background(Color(0xF00F1115)),
            ) {
                val back = { overlay = LiveOverlay.ACTIONS }
                when (panel) {
                    SidePanel.OPTIONS -> OptionsPanel(player, settings, rawName = row.item.name, focusOnOpen = true)
                    SidePanel.AUDIO -> TrackPicker(player, TrackKind.AUDIO, focusOnOpen = true, onDone = back)
                    SidePanel.TEXT -> TrackPicker(player, TrackKind.TEXT, focusOnOpen = true, onDone = back)
                }
            }
        }
    }
}
