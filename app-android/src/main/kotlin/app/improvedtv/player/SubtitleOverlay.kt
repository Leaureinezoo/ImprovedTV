package app.improvedtv.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue

/**
 * Sous-titres dessinés par-dessus la vidéo (retour du Pixel, 15/12 : sans PlayerView, rien ne les affichait).
 * Texte : en bas, centré, sur fond sombre, à une taille proportionnelle à l'image (comme Media3 par défaut).
 * Images (DVB, PGS) : à la place et à la taille données par le flux, en fractions de l'image.
 */
@Composable
fun SubtitleOverlay(cues: List<Cue>, widthPx: Int, heightPx: Int, modifier: Modifier = Modifier) {
    if (cues.isEmpty() || widthPx <= 0 || heightPx <= 0) return
    val density = LocalDensity.current
    Box(modifier.fillMaxSize()) {
        cues.filter { it.bitmap != null }.forEach { cue -> BitmapCue(cue, widthPx, heightPx) }
        val text = cues.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }.joinToString("\n")
        if (text.isNotEmpty()) {
            val fontSize = with(density) { (heightPx * TEXT_SIZE_FRACTION).toSp() }
            Text(
                text,
                color = Color.White,
                fontSize = fontSize,
                lineHeight = fontSize * 1.2f,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = with(density) { (heightPx * BOTTOM_MARGIN_FRACTION).toDp() }, start = 16.dp, end = 16.dp)
                    .background(Color(0xAA000000), RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun BitmapCue(cue: Cue, widthPx: Int, heightPx: Int) {
    val bitmap = cue.bitmap ?: return
    val w = if (cue.size != Cue.DIMEN_UNSET) cue.size * widthPx else bitmap.width.toFloat()
    val h = if (cue.bitmapHeight != Cue.DIMEN_UNSET) cue.bitmapHeight * heightPx else w * bitmap.height / bitmap.width
    val anchorX = if (cue.position != Cue.DIMEN_UNSET) cue.position * widthPx else widthPx / 2f
    val x = when (cue.positionAnchor) {
        Cue.ANCHOR_TYPE_MIDDLE -> anchorX - w / 2
        Cue.ANCHOR_TYPE_END -> anchorX - w
        else -> anchorX
    }
    val anchorY = if (cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_FRACTION) cue.line * heightPx else heightPx * (1 - BOTTOM_MARGIN_FRACTION)
    val y = when (cue.lineAnchor) {
        Cue.ANCHOR_TYPE_MIDDLE -> anchorY - h / 2
        Cue.ANCHOR_TYPE_END -> anchorY - h
        else -> if (cue.line == Cue.DIMEN_UNSET) anchorY - h else anchorY
    }
    val density = LocalDensity.current
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.offset { IntOffset(x.toInt(), y.toInt()) }.size(with(density) { w.toDp() }, with(density) { h.toDp() }),
    )
}

/** Taille du texte : 5,33 % de la hauteur de l'image (valeur par défaut de Media3). */
private const val TEXT_SIZE_FRACTION = 0.0533f
private const val BOTTOM_MARGIN_FRACTION = 0.08f
