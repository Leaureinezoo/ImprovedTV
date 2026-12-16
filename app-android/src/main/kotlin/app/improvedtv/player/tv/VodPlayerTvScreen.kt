package app.improvedtv.player.tv

import app.improvedtv.core.player.ViewMode
import app.improvedtv.core.player.PlayerSettings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.improvedtv.feature.live.tv.TvKey
import app.improvedtv.feature.vod.formatPlaybackTime
import app.improvedtv.player.NowPlaying
import app.improvedtv.player.OptionsPanel
import app.improvedtv.player.PlayerController
import app.improvedtv.player.TrackKind
import app.improvedtv.player.TrackPicker
import app.improvedtv.player.VideoSurface
import app.improvedtv.player.playbackMessage
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.delay

private enum class VodPanel { OPTIONS, AUDIO, TEXT }

/**
 * Plein écran d'un film ou d'un épisode sur télé (spec 1c) : OK = lecture / pause, gauche / droite = ±10 s (plus vite
 * en maintenant), bas ou Menu = barre de progression et icônes (−10 s, lecture/pause, +10 s, audio, sous-titres,
 * options) ; retour ferme ce qui est ouvert, sinon revient à la liste (position enregistrée par le lecteur).
 */
@Composable
fun VodPlayerTvScreen(player: PlayerController, settings: PlayerSettings, item: NowPlaying, onBack: () -> Unit, onEnded: (NowPlaying) -> Unit = { onBack() }) {
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val error by player.error.collectAsStateWithLifecycle()
    val playing by player.playing.collectAsStateWithLifecycle()
    var overlay by remember { mutableStateOf(VodOverlay.PROGRESS) } // titre et barre au démarrage ; gauche/droite avancent
    var panel by remember { mutableStateOf(VodPanel.OPTIONS) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var lastKeyAt by remember { mutableLongStateOf(0L) }
    // Touche maintenue : la barre avance tout de suite, le flux n'est déplacé qu'au relâchement (un seul déplacement,
    // pas une réouverture à chaque répétition : certains comptes n'acceptent qu'une connexion).
    var pendingSeekMs by remember { mutableLongStateOf(0L) }
    val rootFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { player.ended.collect { onEnded(it) } }
    LaunchedEffect(Unit) {
        while (true) {
            position = player.positionMs()
            duration = player.durationMs()
            delay(500)
        }
    }
    LaunchedEffect(overlay, lastKeyAt, playing) {
        if (overlay == VodOverlay.NONE || overlay == VodOverlay.PROGRESS) runCatching { rootFocus.requestFocus() }
        if ((overlay == VodOverlay.PROGRESS || overlay == VodOverlay.CONTROLS) && playing) {
            delay(5_000)
            overlay = VodOverlay.NONE
        }
    }
    // Filet de sécurité si le relâchement n'arrive pas : déplacement après une courte pause.
    LaunchedEffect(pendingSeekMs) {
        if (pendingSeekMs != 0L) {
            delay(SEEK_FLUSH_MS)
            player.seekBy(pendingSeekMs)
            pendingSeekMs = 0
        }
    }
    BackHandler {
        val transition = VodPlayerTvKeys.reduce(overlay, TvKey.BACK, 0)
        overlay = transition.overlay
        if (transition.action == VodAction.Close) onBack()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("vodTvPlayer")
            .focusRequester(rootFocus).focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp) {
                    val released = TvKey.of(event.key.nativeKeyCode)
                    if ((released == TvKey.LEFT || released == TvKey.RIGHT) && pendingSeekMs != 0L) {
                        player.seekBy(pendingSeekMs)
                        pendingSeekMs = 0
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val key = TvKey.of(event.key.nativeKeyCode) ?: return@onPreviewKeyEvent false
                if (key == TvKey.BACK) return@onPreviewKeyEvent false // par le gestionnaire de retour d'Android
                lastKeyAt = event.nativeKeyEvent.eventTime
                val transition = VodPlayerTvKeys.reduce(overlay, key, event.nativeKeyEvent.repeatCount)
                if (!transition.handled) return@onPreviewKeyEvent false
                overlay = transition.overlay
                when (val action = transition.action) {
                    VodAction.TogglePause -> player.togglePause()
                    is VodAction.SeekBy ->
                        if (event.nativeKeyEvent.repeatCount == 0) player.seekBy(action.deltaMs) else pendingSeekMs += action.deltaMs
                    VodAction.Close -> onBack()
                    VodAction.None -> Unit
                }
                true
            },
    ) {
        VideoSurface(player, ViewMode.FULLSCREEN, prefs.aspect, Modifier.fillMaxSize())
        playbackMessage(error)?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(24.dp).background(Color(0xAA000000)).padding(12.dp))
        }
        if (overlay != VodOverlay.NONE) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(horizontal = 48.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(item.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
                LinearProgressIndicator(
                    progress = { if (duration > 0) ((position + pendingSeekMs).toFloat() / duration).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = NuitBleutee.Accent, trackColor = Color(0x55FFFFFF), strokeCap = StrokeCap.Round, drawStopIndicator = {},
                )
                Row {
                    Text(formatPlaybackTime((position + pendingSeekMs).coerceAtLeast(0)), color = Color.White, modifier = Modifier.weight(1f))
                    Text(formatPlaybackTime(duration), color = Color.White)
                }
                if (overlay == VodOverlay.CONTROLS) {
                    ActionRow(
                        listOf(
                            PlayerActionItem(AppIcons.Replay10, "Reculer de 10 secondes") { player.seekBy(-10_000) },
                            PlayerActionItem(if (playing) AppIcons.Pause else AppIcons.Play, if (playing) "Pause" else "Lecture") { player.togglePause() },
                            PlayerActionItem(AppIcons.Forward10, "Avancer de 10 secondes") { player.seekBy(10_000) },
                            PlayerActionItem(AppIcons.Audio, "Audio") { panel = VodPanel.AUDIO; overlay = VodOverlay.OPTIONS },
                            PlayerActionItem(AppIcons.Subtitles, "Sous-titres") { panel = VodPanel.TEXT; overlay = VodOverlay.OPTIONS },
                            PlayerActionItem(AppIcons.Settings, "Options") { panel = VodPanel.OPTIONS; overlay = VodOverlay.OPTIONS },
                        ),
                    )
                }
            }
        }
        if (overlay == VodOverlay.OPTIONS) {
            Box(Modifier.align(Alignment.CenterEnd).width(480.dp).fillMaxHeight().background(Color(0xF00F1115))) {
                val back = { overlay = VodOverlay.CONTROLS }
                when (panel) {
                    VodPanel.OPTIONS -> OptionsPanel(player, settings, rawName = null, focusOnOpen = true)
                    VodPanel.AUDIO -> TrackPicker(player, TrackKind.AUDIO, focusOnOpen = true, onDone = back)
                    VodPanel.TEXT -> TrackPicker(player, TrackKind.TEXT, focusOnOpen = true, onDone = back)
                }
            }
        }
    }
}

private const val SEEK_FLUSH_MS = 700L
