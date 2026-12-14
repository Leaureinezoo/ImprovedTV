package app.improvedtv.feature.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.ui.theme.NuitBleutee

fun SyncStep.label(): String = when (this) {
    SyncStep.LIVE -> "Chargement des chaînes…"
    SyncStep.GUIDE -> "Chargement du guide TV…"
    SyncStep.MOVIES -> "Chargement des films…"
    SyncStep.SERIES -> "Chargement des séries…"
}

@Composable
fun SyncProgressScreen(step: SyncStep) = SyncProgressScreen(step.label())

@Composable
fun SyncProgressScreen(message: String) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = NuitBleutee.Accent)
        Text(message, style = MaterialTheme.typography.titleMedium)
        Text("La liste des chaînes s'ouvre dès qu'elle est prête.", color = NuitBleutee.TextSecondary)
    }
}
