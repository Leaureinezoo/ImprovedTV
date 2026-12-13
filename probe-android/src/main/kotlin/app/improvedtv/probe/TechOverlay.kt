package app.improvedtv.probe

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Mesures affichées pendant la lecture. Aucune ne contient l'URL du flux (qui porte les identifiants). */
class TechInfo {
    var video by mutableStateOf("—")
    var videoDecoder by mutableStateOf("—")
    var hdr by mutableStateOf("—")
    var measuredFps by mutableStateOf("—")
    var audio by mutableStateOf("—")
    var audioTracks by mutableStateOf("—")
    var audioDecoder by mutableStateOf("—")
    var audioOutput by mutableStateOf("—")
    var display by mutableStateOf("—")
    var frameRateMatching by mutableStateOf("—")
    var droppedFrames by mutableStateOf(0L)
    var bitrate by mutableStateOf("—")
    var timeToFirstFrame by mutableStateOf("—")
    var error by mutableStateOf("")

    fun lines(): List<Pair<String, String>> = listOf(
        "Vidéo" to video,
        "Cadence mesurée" to measuredFps,
        "Décodeur vidéo" to videoDecoder,
        "Plage dynamique" to hdr,
        "Audio" to audio,
        "Pistes audio" to audioTracks,
        "Décodeur audio" to audioDecoder,
        "Sortie audio" to audioOutput,
        "Écran" to display,
        "Calage de cadence" to frameRateMatching,
        "Images perdues" to droppedFrames.toString(),
        "Débit estimé" to bitrate,
        "1re image" to timeToFirstFrame,
    )
}

@Composable
fun TechOverlay(info: TechInfo, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(12.dp),
    ) {
        for ((label, value) in info.lines()) {
            Text("$label : $value", style = MaterialTheme.typography.bodySmall, color = Color.White)
        }
        if (info.error.isNotEmpty()) {
            Text("Erreur : ${info.error}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFF8A80))
        }
    }
}
