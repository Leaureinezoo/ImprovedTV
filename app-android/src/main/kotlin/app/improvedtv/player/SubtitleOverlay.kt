package app.improvedtv.player

import app.improvedtv.core.player.SubtitlePrefs
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.compositionLocalOf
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

/** Réglages des sous-titres en cours (fournis par Root depuis Réglages > Lecteur). */
val LocalSubtitlePrefs = compositionLocalOf { SubtitlePrefs() }

/**
 * Sous-titres dessinés par-dessus la vidéo (retour du Pixel, 15/12 : sans PlayerView, rien ne les affichait).
 * Texte : en bas, centré ; taille, couleur et fond selon Réglages > Lecteur > Sous-titres ([LocalSubtitlePrefs]) ;
 * sans fond, un contour sombre garde les lettres lisibles.
 * Images (DVB, PGS) : à la place et à la taille données par le flux, en fractions de l'image.
 */
@Composable
fun SubtitleOverlay(cues: List<Cue>, widthPx: Int, heightPx: Int, modifier: Modifier = Modifier) {
    if (cues.isEmpty() || widthPx <= 0 || heightPx <= 0) return
    val density = LocalDensity.current
    val prefs = LocalSubtitlePrefs.current
    Box(modifier.fillMaxSize()) {
        cues.filter { it.bitmap != null }.forEach { cue -> BitmapCue(cue, widthPx, heightPx) }
        val text = cues.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }.joinToString("\n")
        if (text.isNotEmpty()) {
            val fontSize = with(density) { (heightPx * prefs.size.fraction).toSp() }
            val background = prefs.background.argb?.let(::Color)
            Text(
                text,
                color = Color(prefs.color.argb),
                fontSize = fontSize,
                lineHeight = fontSize * 1.2f,
                textAlign = TextAlign.Center,
                style = if (background == null) TextStyle(shadow = Shadow(Color.Black, Offset(2f, 2f), blurRadius = 6f)) else TextStyle.Default,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = with(density) { (heightPx * BOTTOM_MARGIN_FRACTION).toDp() }, start = 16.dp, end = 16.dp)
                    .then(if (background != null) Modifier.testTag("subtitleBackground").background(background, RoundedCornerShape(4.dp)) else Modifier)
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

private const val BOTTOM_MARGIN_FRACTION = 0.08f
