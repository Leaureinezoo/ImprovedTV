package app.improvedtv.player

import android.view.SurfaceView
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
 * passer de l'aperçu au plein écran change de surface sans rouvrir le flux. L'écran reste allumé pendant la lecture.
 */
@Composable
fun VideoSurface(player: PlayerController, mode: ViewMode, aspect: AspectMode, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val surface = remember { SurfaceView(context).apply { keepScreenOn = true } }
    DisposableEffect(surface, mode) {
        player.attach(surface, mode)
        onDispose { player.detach(surface) }
    }
    val videoAspect by player.videoAspect.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val (w, h) = VideoFrame.size(constraints.maxWidth, constraints.maxHeight, videoAspect, aspect)
        val density = LocalDensity.current
        Box(Modifier.requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() })) {
            AndroidView(factory = { surface }, modifier = Modifier.requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() }))
        }
    }
}
