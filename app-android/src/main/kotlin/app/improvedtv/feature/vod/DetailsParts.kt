package app.improvedtv.feature.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import java.util.Locale

/** Durée lisible : « 1 h 52 », « 47 min ». */
fun formatMinutes(minutes: Int): String = when {
    minutes >= 60 -> "${minutes / 60} h ${"%02d".format(minutes % 60)}"
    else -> "$minutes min"
}

/** Note du fournisseur à la française : « 8,5 ». */
fun formatRating(rating: Double): String = String.format(Locale.FRENCH, "%.1f", rating).removeSuffix(",0")

/** Temps restant d'une reprise : « Il reste 1 h 10 ». */
fun remainingLabel(positionMs: Long, durationMs: Long): String? {
    val minutes = ((durationMs - positionMs) / 60_000).toInt()
    return if (durationMs <= 0 || minutes <= 0) null else "Il reste ${formatMinutes(minutes)}"
}

/**
 * En-tête de fiche, mise en page B : l'affiche à gauche, à droite le titre, la ligne d'infos (année, durée…),
 * le genre et la note avec le badge de qualité. Une donnée absente fait disparaître sa ligne.
 */
@Composable
fun DetailsHeader(
    posterUrl: String?,
    title: String,
    quality: String?,
    infoLine: String?,
    genre: String?,
    rating: Double?,
    posterWidth: Dp,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DetailsPoster(posterUrl, title, posterWidth)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            infoLine?.let { Text(it, color = NuitBleutee.TextSecondary) }
            genre?.let { Text(it, color = NuitBleutee.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (rating != null || quality != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rating?.let {
                        Icon(AppIcons.Star, contentDescription = "Note", tint = NuitBleutee.TextSecondary, modifier = Modifier.size(16.dp))
                        Text(formatRating(it), color = NuitBleutee.TextSecondary)
                    }
                    quality?.let { QualityTag(it) }
                }
            }
        }
    }
}

@Composable
private fun DetailsPoster(url: String?, title: String, width: Dp) {
    var failed by remember(url) { mutableStateOf(url.isNullOrBlank()) }
    val widthPx = (width.value * 3).toInt()
    Box(Modifier.size(width, width * 1.5f).clip(RoundedCornerShape(8.dp)).background(NuitBleutee.Panel)) {
        if (failed) {
            Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.Center).padding(8.dp))
        } else {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).size(widthPx, widthPx * 3 / 2).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun QualityTag(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = NuitBleutee.TextSecondary,
        modifier = Modifier.border(1.dp, NuitBleutee.TextSecondary, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** Résumé replié sur 4 lignes ; « Plus » / « Moins ». */
@Composable
fun Synopsis(plot: String) {
    var expanded by rememberSaveable(plot) { mutableStateOf(false) }
    Column(Modifier.clickable { expanded = !expanded }) {
        Text(plot, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
        if (plot.length > 180) {
            Text(if (expanded) "Moins" else "Plus", color = NuitBleutee.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** « Avec … » et « Réalisation … ». */
@Composable
fun People(cast: String?, director: String?) {
    if (cast == null && director == null) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cast?.let { PeopleLine("Avec", it) }
        director?.let { PeopleLine("Réalisation", it) }
    }
}

@Composable
private fun PeopleLine(label: String, value: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(label) }
            append("  ")
            withStyle(SpanStyle(color = NuitBleutee.TextSecondary)) { append(value) }
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Contour de focus bien visible à la télécommande (un bouton Material le marque à peine). */
fun Modifier.focusRing(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused }.then(if (focused) Modifier.border(3.dp, NuitBleutee.FocusOutline, shape) else Modifier)
}
