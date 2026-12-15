package app.improvedtv.player.phone

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.feature.live.phone.QualityBadge
import app.improvedtv.player.OptionsPanel
import app.improvedtv.player.PlayerController
import app.improvedtv.player.PlayerSettings
import app.improvedtv.player.TrackKind
import app.improvedtv.player.TrackPicker
import app.improvedtv.player.VideoSurface
import app.improvedtv.player.ViewMode
import app.improvedtv.player.playbackMessage
import app.improvedtv.ui.theme.AppIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private enum class Sheet { AUDIO, TEXT, OPTIONS }

/**
 * Plein écran du direct sur téléphone (spec 1c) : un appui affiche les commandes (chaîne précédente / suivante, liste,
 * programme TV, audio, sous-titres, favori, options) ; un glissement vertical change de chaîne. Pas de pause en direct.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LivePlayerPhoneScreen(player: PlayerController, settings: PlayerSettings, vm: LiveViewModel, start: ChannelRow, onBack: () -> Unit) {
    var row by remember { mutableStateOf(start) }
    var controlsVisible by remember { mutableStateOf(true) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val error by player.error.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val swipeThreshold = with(LocalDensity.current) { 80.dp.toPx() }

    // Zaps traités l'un après l'autre, chacun à partir de la chaîne précédente : deux appuis rapides = deux chaînes plus loin.
    val zapLock = remember { Mutex() }
    fun zap(forward: Boolean) {
        scope.launch {
            zapLock.withLock {
                val next = vm.zap(row.item.id, forward) ?: return@withLock
                row = next
                controlsVisible = true
                vm.nowPlaying(next)?.let(player::play)
            }
        }
    }

    ImmersiveLandscape()
    BackHandler { if (sheet != null) sheet = null else onBack() }
    LaunchedEffect(controlsVisible, row, sheet) {
        if (controlsVisible && sheet == null) {
            delay(4_000)
            controlsVisible = false
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("livePlayer")
            .pointerInput(Unit) { detectTapGestures(onTap = { controlsVisible = !controlsVisible }) }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total < -swipeThreshold) zap(forward = true) else if (total > swipeThreshold) zap(forward = false)
                    },
                ) { _, dy -> total += dy }
            },
    ) {
        VideoSurface(player, ViewMode.FULLSCREEN, prefs.aspect, Modifier.fillMaxSize())
        playbackMessage(error)?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(24.dp)
                .background(Color(0xAA000000)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Controls(
                row = row,
                onBack = onBack,
                onPrevious = { zap(forward = false) },
                onNext = { zap(forward = true) },
                onAudio = { sheet = Sheet.AUDIO },
                onSubtitles = { sheet = Sheet.TEXT },
                onFavorite = {
                    vm.toggleFavorite(row.item.id)
                    row = row.copy(isFavorite = !row.isFavorite)
                },
                onOptions = { sheet = Sheet.OPTIONS },
            )
        }
    }
    sheet?.let { current ->
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            when (current) {
                Sheet.AUDIO -> TrackPicker(player, TrackKind.AUDIO) { sheet = null }
                Sheet.TEXT -> TrackPicker(player, TrackKind.TEXT) { sheet = null }
                Sheet.OPTIONS -> OptionsPanel(player, settings, rawName = row.item.name)
            }
        }
    }
}

@Composable
private fun Controls(
    row: ChannelRow,
    onBack: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onFavorite: () -> Unit,
    onOptions: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().align(Alignment.TopStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ControlIcon(AppIcons.List, "Liste des chaînes", onBack)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(row.name.title, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    row.name.quality?.let { QualityBadge(it) }
                }
                row.now?.let { Text(it.title, color = Color(0xFFCCCCCC), style = MaterialTheme.typography.bodySmall, maxLines = 1) }
            }
            ControlIcon(AppIcons.Guide, "Programme TV (bientôt)", {}, enabled = false)
            ControlIcon(AppIcons.Audio, "Audio", onAudio)
            ControlIcon(AppIcons.Subtitles, "Sous-titres", onSubtitles)
            ControlIcon(if (row.isFavorite) AppIcons.Star else AppIcons.StarBorder, if (row.isFavorite) "Retirer des favoris" else "Ajouter aux favoris", onFavorite)
            ControlIcon(AppIcons.Settings, "Options", onOptions)
        }
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(64.dp)) {
            ControlIcon(AppIcons.Previous, "Chaîne précédente", onPrevious, size = 56)
            ControlIcon(AppIcons.Next, "Chaîne suivante", onNext, size = 56)
        }
    }
}

@Composable
private fun ControlIcon(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true, size: Int = 28) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size((size + 20).dp)) {
        Icon(icon, contentDescription = label, tint = if (enabled) Color.White else Color(0x66FFFFFF), modifier = Modifier.size(size.dp))
    }
}

/** Plein écran : barres système masquées et paysage, rétablis en quittant le lecteur. */
@Composable
private fun ImmersiveLandscape() {
    val activity = LocalContext.current as? Activity ?: return
    val view = LocalView.current
    DisposableEffect(activity) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        val previousOrientation = activity.requestedOrientation
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = previousOrientation
        }
    }
}
