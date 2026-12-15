package app.improvedtv.feature.programme

import app.improvedtv.ui.listPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.epg.ProgrammeRow
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.tv.hour
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.NuitBleutee

/**
 * Programme TV d'une chaîne (téléphone et télé) : jours en en-têtes, programme en cours mis en évidence avec sa
 * progression, liste placée sur lui (et focus dessus à la télécommande ; chaque ligne reçoit le focus pour défiler).
 */
@Composable
fun ProgrammeScreen(vm: ProgrammeViewModel, channel: ChannelRow, nowEpochSeconds: () -> Long, onBack: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    TitledScreen("Programme TV · ${channel.name.title}", onBack) {
        when (val s = ui) {
            ProgrammeUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = NuitBleutee.Accent) }
            is ProgrammeUi.Empty -> Text(s.message, color = NuitBleutee.TextSecondary, modifier = Modifier.padding(24.dp))
            is ProgrammeUi.Loaded -> Loaded(s, nowEpochSeconds())
        }
    }
}

private sealed interface Line {
    data class Day(val label: String) : Line
    data class Show(val programme: ProgrammeRow) : Line
}

@Composable
private fun Loaded(ui: ProgrammeUi.Loaded, now: Long) {
    val lines = remember(ui) { ui.days.flatMap { day -> listOf<Line>(Line.Day(day.label)) + day.programmes.map { Line.Show(it) } } }
    val currentIndex = remember(lines, ui.nowId) {
        lines.indexOfFirst { it is Line.Show && (it.programme.channelId to it.programme.startEpochSeconds) == ui.nowId }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 1).coerceAtLeast(0))
    val currentFocus = remember { FocusRequester() }
    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0) {
            withFrameNanos {}
            runCatching { currentFocus.requestFocus() }
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (ui.source == ProgrammeSource.SHORT_EPG) {
            Text("Guide court du fournisseur : seuls les prochains programmes sont connus.", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = listPadding()) {
            items(lines.size, key = { index -> lines[index].let { if (it is Line.Show) "p-${it.programme.startEpochSeconds}" else "d-${(it as Line.Day).label}" } }) { index ->
                when (val line = lines[index]) {
                    is Line.Day -> Text(line.label, style = MaterialTheme.typography.titleMedium, color = NuitBleutee.TextSecondary, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
                    is Line.Show -> ProgrammeLine(line.programme, now, if (index == currentIndex) Modifier.focusRequester(currentFocus) else Modifier)
                }
            }
        }
    }
}

@Composable
private fun ProgrammeLine(p: ProgrammeRow, now: Long, modifier: Modifier) {
    val current = p.startEpochSeconds <= now && now < p.stopEpochSeconds
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .background(
                when {
                    focused -> NuitBleutee.Focus
                    current -> NuitBleutee.Selected
                    else -> Color.Transparent
                },
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(hour(p.startEpochSeconds), modifier = Modifier.width(56.dp), color = if (current) NuitBleutee.Accent else NuitBleutee.TextSecondary)
        Column(Modifier.weight(1f)) {
            Text(p.title, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal)
            p.subTitle?.let { Text(it, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall) }
            if (current) {
                val span = (p.stopEpochSeconds - p.startEpochSeconds).coerceAtLeast(1)
                LinearProgressIndicator(
                    progress = { ((now - p.startEpochSeconds).toFloat() / span).coerceIn(0f, 1f) },
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth(0.6f).height(3.dp),
                    color = NuitBleutee.Accent, trackColor = NuitBleutee.Selected, strokeCap = StrokeCap.Round, drawStopIndicator = {},
                )
            }
        }
        Text("– ${hour(p.stopEpochSeconds)}", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
    }
}
