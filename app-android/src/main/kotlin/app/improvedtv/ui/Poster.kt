package app.improvedtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import app.improvedtv.feature.vod.PosterRow
import app.improvedtv.ui.theme.NuitBleutee

/** Affiche (2:3) chargée à la taille affichée, sinon tuile avec le titre ; barre de reprise ; titre et badge dessous. */
@Composable
fun Poster(row: PosterRow, modifier: Modifier = Modifier, widthPx: Int = 300) {
    var failed by remember(row.item.imageUrl) { mutableStateOf(row.item.imageUrl.isNullOrBlank()) }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(NuitBleutee.Panel)) {
            if (failed) {
                Text(
                    row.name.title,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.align(Alignment.Center).padding(8.dp),
                )
            } else {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(row.item.imageUrl).size(widthPx, widthPx * 3 / 2).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { failed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            row.resume?.takeIf { !it.finished }?.let { resume ->
                LinearProgressIndicator(
                    progress = { resume.fraction },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                    color = NuitBleutee.Accent,
                    trackColor = Color(0x66000000),
                    strokeCap = StrokeCap.Butt,
                    drawStopIndicator = {},
                )
            }
        }
        Text(
            row.name.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        row.resume?.episode?.takeIf { row.resume?.finished == false }?.let {
            Text("S${it.season} E${it.number}", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
    }
}
