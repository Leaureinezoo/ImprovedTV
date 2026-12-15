package app.improvedtv.feature.vod

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import app.improvedtv.core.userdata.ResumePoint

/** « 0:42 », « 12:05 », « 1:02:03 ». */
fun formatPlaybackTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Ouverture d'un titre commencé (spec 1c) : « Reprendre à … » ou « Depuis le début ». */
@Composable
fun ResumeDialog(title: String, resume: ResumePoint, onResume: () -> Unit, onFromStart: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = null,
        confirmButton = {
            Column {
                TextButton(onClick = onResume) { Text("Reprendre à ${formatPlaybackTime(resume.positionMs)}") }
                TextButton(onClick = onFromStart) { Text("Depuis le début") }
            }
        },
    )
}
