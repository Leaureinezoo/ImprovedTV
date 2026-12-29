package app.improvedtv.player

import app.improvedtv.core.player.AspectMode
import app.improvedtv.core.player.PlayerSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.ui.theme.NuitBleutee

/** Options du lecteur (téléphone et télé) : format d'image, calage de cadence, relancer le flux, infos techniques. */
@Composable
fun OptionsPanel(player: PlayerController, settings: PlayerSettings, rawName: String?, modifier: Modifier = Modifier, focusOnOpen: Boolean = false) {
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val initial = remember { FocusRequester() }
    if (focusOnOpen) {
        LaunchedEffect(Unit) {
            withFrameNanos {}
            runCatching { initial.requestFocus() }
        }
    }
    var showTech by rememberSaveable { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Options", style = MaterialTheme.typography.titleLarge)
        Text("Format d'image", color = NuitBleutee.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AspectMode.entries.forEach { mode ->
                FilterChip(
                    selected = prefs.aspect == mode,
                    onClick = { settings.update { it.copy(aspect = mode) } },
                    label = { Text(mode.label) },
                    modifier = if (mode == prefs.aspect) Modifier.focusRequester(initial) else Modifier,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Calage de cadence")
                Text("La télé adopte la fréquence de la chaîne en plein écran.", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = prefs.frameRateMatching, onCheckedChange = { on -> settings.update { it.copy(frameRateMatching = on) } })
        }
        OutlinedButton(onClick = player::restart) { Text("Relancer le flux") }
        TextButton(onClick = { showTech = !showTech }) { Text(if (showTech) "Masquer les infos techniques" else "Infos techniques") }
        if (showTech) TechInfoLines(player, rawName)
    }
}

@Composable
private fun TechInfoLines(player: PlayerController, rawName: String?) {
    val info by player.techInfo.collectAsStateWithLifecycle()
    val fps by player.contentFps.collectAsStateWithLifecycle()
    val lines = listOfNotNull(
        rawName?.let { "Nom chez le fournisseur" to it },
        "Vidéo" to info.video,
        "Décodeur vidéo" to info.videoDecoder,
        "Dynamique" to info.hdr,
        "Cadence mesurée" to (fps?.let { "%.3f im/s".format(it) } ?: "—"),
        "Audio" to info.audio,
        "Pistes audio" to info.audioTracks,
        "Sortie audio" to info.audioOutput,
        "Débit" to info.bitrate,
        "Images perdues" to info.droppedFrames.toString(),
        "Démarrage" to (info.timeToFirstFrameMs?.let { "$it ms" } ?: "—"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { (label, value) ->
            Row {
                Text("$label : ", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
                Text(value, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * Choix « Audio » ou « Sous-titres » : les pistes que l'appareil ne sait pas lire sont signalées. [focusOnOpen] (télé) :
 * le focus va sur la piste en cours dès l'ouverture, sinon la télécommande ne sélectionnerait rien.
 */
@Composable
fun TrackPicker(player: PlayerController, kind: TrackKind, modifier: Modifier = Modifier, focusOnOpen: Boolean = false, onDone: () -> Unit) {
    val tracks by player.tracks.collectAsStateWithLifecycle()
    val options = tracks[kind].orEmpty()
    val initial = remember { FocusRequester() }
    val selectedIndex = options.indexOfFirst { it.selected }
    // Index de la ligne qui reçoit le focus : la piste en cours, sinon la première ligne.
    val focusIndex = if (kind == TrackKind.TEXT) (if (selectedIndex >= 0) selectedIndex + 1 else 0) else selectedIndex.coerceAtLeast(0)
    if (focusOnOpen) {
        LaunchedEffect(Unit) {
            withFrameNanos {}
            runCatching { initial.requestFocus() }
        }
    }
    fun Modifier.initialFocus(index: Int) = if (index == focusIndex) focusRequester(initial) else this
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (kind == TrackKind.AUDIO) "Audio" else "Sous-titres", style = MaterialTheme.typography.titleLarge)
        if (kind == TrackKind.TEXT) {
            TrackChoice("Désactivés", selected = options.none { it.selected }, enabled = true, Modifier.initialFocus(0)) {
                player.selectTrack(kind, null)
                onDone()
            }
        }
        if (options.isEmpty() && kind == TrackKind.AUDIO) Text("Aucune piste audio", color = NuitBleutee.TextSecondary)
        options.forEachIndexed { index, option ->
            val label = if (option.supported) option.label else "${option.label} — non pris en charge sur cet appareil"
            val row = if (kind == TrackKind.TEXT) index + 1 else index
            TrackChoice(label, option.selected, enabled = option.supported, Modifier.initialFocus(row)) {
                player.selectTrack(kind, option.id)
                onDone()
            }
        }
    }
}

@Composable
private fun TrackChoice(label: String, selected: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), color = if (selected) NuitBleutee.Accent else MaterialTheme.colorScheme.onSurface)
    }
}

/** Message affiché à la place d'un silence ou d'un écran noir inexpliqués. */
fun playbackMessage(error: String?): String? = when (error) {
    null -> null
    PlayerController.AUDIO_UNSUPPORTED -> "Son Dolby pas encore pris en charge sur cet appareil"
    PlayerController.USED_ELSEWHERE ->
        "Le direct a été coupé plusieurs fois de suite. Ton abonnement est sans doute utilisé sur un autre appareil. " +
            "Arrête-le, puis choisis à nouveau la chaîne."
    "ERROR_CODE_DECODING_FAILED", "ERROR_CODE_DECODER_INIT_FAILED", "ERROR_CODE_DECODER_QUERY_FAILED",
    "ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES", "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED",
    -> "Cet appareil ne sait pas décoder cette vidéo (format trop lourd, par exemple 4K HEVC 10 bits)."
    "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT", "ERROR_CODE_TIMEOUT",
    -> "Le serveur ne répond pas. Réessaie dans un instant."
    "ERROR_CODE_IO_BAD_HTTP_STATUS", "ERROR_CODE_IO_FILE_NOT_FOUND" -> "Ce contenu n'est pas disponible chez le fournisseur."
    else -> "Lecture impossible ($error)" // code gardé : il aide à comprendre un cas imprévu
}
