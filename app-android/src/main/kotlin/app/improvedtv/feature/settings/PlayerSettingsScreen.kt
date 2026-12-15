package app.improvedtv.feature.settings

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.xtream.OutputFormat
import app.improvedtv.player.PlayerSettings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.NuitBleutee

/** Réglages > Lecteur : aperçu vidéo (télé), calage de cadence, format du direct (TS par défaut). */
@Composable
fun PlayerSettingsScreen(settings: PlayerSettings, onBack: () -> Unit) {
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    TitledScreen("Lecteur", onBack) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 720.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Toggle("Aperçu vidéo (télé)", "Premier OK sur une chaîne : aperçu dans la fiche ; désactivé : plein écran directement.", prefs.previewEnabled) { on ->
            settings.update { it.copy(previewEnabled = on) }
        }
        Toggle("Calage de cadence", "La télé adopte la fréquence de la chaîne au passage en plein écran (bref écran noir).", prefs.frameRateMatching) { on ->
            settings.update { it.copy(frameRateMatching = on) }
        }
        Text("Format du direct")
        Text("TS démarre plus vite ; M3U8 sert de secours automatique.", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(OutputFormat.TS to "TS", OutputFormat.M3U8 to "M3U8").forEach { (format, label) ->
                FilterChip(selected = prefs.liveFormat == format, onClick = { settings.update { it.copy(liveFormat = format) } }, label = { Text(label) })
            }
        }
    }
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
