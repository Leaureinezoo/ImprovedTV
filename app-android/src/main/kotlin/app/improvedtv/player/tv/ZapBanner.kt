package app.improvedtv.player.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.improvedtv.core.epg.NowNext
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.phone.NowLine
import app.improvedtv.feature.live.phone.QualityBadge
import app.improvedtv.feature.live.tv.hour
import app.improvedtv.ui.ChannelLogo
import app.improvedtv.ui.theme.NuitBleutee

/**
 * Bandeau du bas : logo, nom + badge, programme en cours avec progression, programme suivant ; leur résumé si
 * [details] (second OK en plein écran), sinon l'indication « OK : résumé ».
 */
@Composable
fun ZapBanner(
    row: ChannelRow,
    programme: NowNext?,
    nowEpochSeconds: Long,
    modifier: Modifier = Modifier,
    details: Boolean = false,
    below: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(horizontal = 48.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ChannelLogo(row.item.imageUrl, row.name.title, 56.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row.name.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
                    row.name.quality?.let { QualityBadge(it) }
                }
                programme?.now?.let { now ->
                    Text("${hour(now.startEpochSeconds)} – ${hour(now.stopEpochSeconds)} · ${now.title}", color = Color.White)
                    Column(Modifier.fillMaxWidth(0.6f)) { NowLine(now.copy(title = ""), nowEpochSeconds) }
                    if (details) now.description?.let { Text(it, color = NuitBleutee.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                }
                programme?.next?.let { next ->
                    Text("Ensuite · ${hour(next.startEpochSeconds)} ${next.title}", color = NuitBleutee.TextSecondary)
                    if (details) next.description?.let { Text(it, color = NuitBleutee.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
                if (!details && programme?.now != null) {
                    Text("OK : résumé", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        below()
    }
}
