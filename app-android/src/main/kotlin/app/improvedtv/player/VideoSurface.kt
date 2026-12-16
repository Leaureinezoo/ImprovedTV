package app.improvedtv.player

import app.improvedtv.core.player.ViewMode
import app.improvedtv.core.player.AspectMode
import android.app.Activity
import android.view.SurfaceView
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Surface vidéo (SurfaceView, indispensable au HDR) rattachée au lecteur unique tant qu'elle est affichée :
 * passer de l'aperçu au plein écran change de surface sans rouvrir le flux. L'écran reste allumé tant qu'elle est affichée.
 */
@Composable
fun VideoSurface(player: PlayerController, mode: ViewMode, aspect: AspectMode, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val surface = remember { SurfaceView(context) }
    DisposableEffect(surface, mode) {
        player.attach(surface, mode)
        onDispose { player.detach(surface) }
    }
    // L'écran ne s'éteint pas tant qu'une vidéo est affichée (drapeau de la fenêtre : celui d'une SurfaceView ne suffit pas).
    val window = (context as? Activity)?.window
    DisposableEffect(window) {
        window?.let(ScreenOn::acquire)
        onDispose { window?.let(ScreenOn::release) }
    }
    val videoAspect by player.videoAspect.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val (w, h) = VideoFrame.size(constraints.maxWidth, constraints.maxHeight, videoAspect, aspect)
        val density = LocalDensity.current
        val cues by player.cues.collectAsStateWithLifecycle()
        Box(Modifier.requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() })) {
            AndroidView(factory = { surface }, modifier = Modifier.requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() }))
            SubtitleOverlay(cues, w, h)
        }
    }
}

/** Écran allumé tant qu'au moins une vidéo est affichée (l'aperçu et le plein écran se relaient sans trou). */
private object ScreenOn {
    private var count = 0

    fun acquire(window: Window) {
        if (count++ == 0) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun release(window: Window) {
        if (--count == 0) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
