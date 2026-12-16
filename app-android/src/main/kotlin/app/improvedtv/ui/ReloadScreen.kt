package app.improvedtv.ui

import app.improvedtv.core.session.ManualLoad
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.improvedtv.core.sync.StepStatus
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

private fun SyncStep.title() = when (this) {
    SyncStep.LIVE -> "Direct"
    SyncStep.GUIDE -> "Guide TV"
    SyncStep.MOVIES -> "Films"
    SyncStep.SERIES -> "Séries"
}

/**
 * Chargement lancé à la main (révision du 15/12) : il remplace l'app jusqu'au bout, étapes cochées une à une ; retour
 * sans effet. En échec : la raison, « Réessayer » (les étapes en échec seulement) et « Playlists », rien d'autre.
 */
@Composable
fun ReloadScreen(load: ManualLoad, onRetry: () -> Unit, onPlaylists: () -> Unit) {
    BackHandler {} // rien ne se quitte pendant un chargement manuel
    val retryFocus = remember { FocusRequester() }
    val failed = load.failure != null
    LaunchedEffect(failed) { if (failed) runCatching { retryFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (load.title.isBlank()) "Chargement de la playlist" else "Chargement de « ${load.title} »", style = MaterialTheme.typography.headlineSmall)
            load.progress.forEach { (step, progress) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        when (progress.status) {
                            StepStatus.DONE, StepStatus.UNAVAILABLE -> Icon(AppIcons.Check, contentDescription = "Terminé", tint = NuitBleutee.Accent)
                            StepStatus.RUNNING -> CircularProgressIndicator(Modifier.size(20.dp), color = NuitBleutee.Accent, strokeWidth = 2.dp)
                            StepStatus.FAILED -> Icon(AppIcons.Warning, contentDescription = "Échec", tint = MaterialTheme.colorScheme.error)
                            StepStatus.PENDING -> Unit
                        }
                    }
                    val label = step.title() + if (progress.status == StepStatus.UNAVAILABLE) " (indisponible)" else ""
                    Text(label, color = if (progress.status == StepStatus.PENDING) NuitBleutee.TextSecondary else NuitBleutee.Text)
                }
            }
            load.failure?.let { reason ->
                Text(reason, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) { Text("Réessayer") }
                    OutlinedButton(onClick = onPlaylists) { Text("Playlists") }
                }
            }
        }
    }
}
