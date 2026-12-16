package app.improvedtv.player.phone

import app.improvedtv.core.player.ViewMode
import app.improvedtv.core.player.PlayerSettings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

private enum class VodSheet { AUDIO, TEXT, OPTIONS }

/**
 * Plein écran d'un film ou d'un épisode sur téléphone (spec 1c) : un appui affiche les commandes (audio, sous-titres
 * et options en haut à droite ; −10 s, lecture/pause, +10 s au centre ; barre de progression en bas) ; double appui
 * à gauche ou à droite = ±10 s. La position est enregistrée par le lecteur (ProgressSaver).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VodPlayerPhoneScreen(player: PlayerController, settings: PlayerSettings, item: NowPlaying, onBack: () -> Unit, onEnded: (NowPlaying) -> Unit = { onBack() }) {
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val error by player.error.collectAsStateWithLifecycle()
    val playing by player.playing.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var sheet by remember { mutableStateOf<VodSheet?>(null) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf<Float?>(null) }

    ImmersiveMode()
    BackHandler { if (sheet != null) sheet = null else onBack() }
    LaunchedEffect(Unit) { player.ended.collect { onEnded(it) } }
    LaunchedEffect(Unit) {
        while (true) {
            position = player.positionMs()
            duration = player.durationMs()
            delay(500)
        }
    }
    LaunchedEffect(controlsVisible, sheet, playing) {
        if (controlsVisible && sheet == null && playing) {
            delay(4_000)
            controlsVisible = false
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("vodPlayer").pointerInput(Unit) {
            detectTapGestures(
                onTap = { controlsVisible = !controlsVisible },
                onDoubleTap = { offset ->
                    player.seekBy(if (offset.x < size.width / 2) -10_000 else 10_000)
                    controlsVisible = true
                },
            )
        },
    ) {
        VideoSurface(player, ViewMode.FULLSCREEN, prefs.aspect, Modifier.fillMaxSize())
        playbackMessage(error)?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(24.dp)
                .background(Color(0xAA000000)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000)).safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().align(Alignment.TopStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    VodIcon(AppIcons.Back, "Retour", onClick = onBack)
                    Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                    VodIcon(AppIcons.Audio, "Audio") { sheet = VodSheet.AUDIO }
                    VodIcon(AppIcons.Subtitles, "Sous-titres") { sheet = VodSheet.TEXT }
                    VodIcon(AppIcons.Settings, "Options") { sheet = VodSheet.OPTIONS }
                }
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    VodIcon(AppIcons.Replay10, "Reculer de 10 secondes", size = 44) { player.seekBy(-10_000) }
                    VodIcon(if (playing) AppIcons.Pause else AppIcons.Play, if (playing) "Pause" else "Lecture", size = 64, onClick = player::togglePause)
                    VodIcon(AppIcons.Forward10, "Avancer de 10 secondes", size = 44) { player.seekBy(10_000) }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Slider(
                        value = dragging ?: if (duration > 0) position.toFloat() / duration else 0f,
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            dragging?.let { player.seekTo((it * duration).toLong()) }
                            dragging = null
                        },
                        colors = SliderDefaults.colors(thumbColor = NuitBleutee.Accent, activeTrackColor = NuitBleutee.Accent),
                    )
                    Row {
                        Text(formatPlaybackTime(dragging?.let { (it * duration).toLong() } ?: position), color = Color.White, modifier = Modifier.weight(1f))
                        Text(formatPlaybackTime(duration), color = Color.White)
                    }
                }
            }
        }
    }
    sheet?.let { current ->
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            when (current) {
                VodSheet.AUDIO -> TrackPicker(player, TrackKind.AUDIO) { sheet = null }
                VodSheet.TEXT -> TrackPicker(player, TrackKind.TEXT) { sheet = null }
                VodSheet.OPTIONS -> OptionsPanel(player, settings, rawName = null)
            }
        }
    }
}

@Composable
private fun VodIcon(icon: ImageVector, label: String, size: Int = 28, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size((size + 20).dp)) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(size.dp))
    }
}
