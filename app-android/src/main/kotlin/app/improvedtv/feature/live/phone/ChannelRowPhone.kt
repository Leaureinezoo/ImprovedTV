package app.improvedtv.feature.live.phone

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.improvedtv.core.epg.ProgrammeRow
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.ui.ChannelLogo
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

/** Ligne « version B » : logo, nom nettoyé + badge, programme en cours et fine barre de progression, étoile si favori. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChannelRowPhone(row: ChannelRow, nowEpochSeconds: Long, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChannelLogo(row.item.imageUrl, row.name.title, 44.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(row.name.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                row.name.quality?.let { QualityBadge(it) }
            }
            row.now?.let { NowLine(it, nowEpochSeconds) }
        }
        if (row.isFavorite) Icon(AppIcons.Star, contentDescription = "Favori", tint = Color(0xFFF5C451), modifier = Modifier.size(18.dp))
    }
}

@Composable
fun QualityBadge(quality: String) {
    Text(
        quality,
        fontSize = 10.sp,
        color = NuitBleutee.TextSecondary,
        modifier = Modifier.border(1.dp, NuitBleutee.TextSecondary.copy(alpha = 0.6f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
    )
}

@Composable
fun NowLine(programme: ProgrammeRow, nowEpochSeconds: Long) {
    Text(programme.title, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val length = (programme.stopEpochSeconds - programme.startEpochSeconds).coerceAtLeast(1)
    val progress = ((nowEpochSeconds - programme.startEpochSeconds).toFloat() / length).coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.padding(top = 4.dp).fillMaxWidth(0.8f).height(2.dp),
        color = NuitBleutee.Accent,
        trackColor = NuitBleutee.Selected,
        strokeCap = StrokeCap.Round,
        drawStopIndicator = {},
    )
}
