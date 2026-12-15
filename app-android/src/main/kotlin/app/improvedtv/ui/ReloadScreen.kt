package app.improvedtv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.sync.SyncState
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.flow.StateFlow

private fun SyncStep.title() = when (this) {
    SyncStep.LIVE -> "Chaînes"
    SyncStep.GUIDE -> "Guide TV"
    SyncStep.MOVIES -> "Films"
    SyncStep.SERIES -> "Séries"
}

/**
 * « Recharger maintenant » : écran de chargement qui remplace l'app jusqu'à la fin (retour du Pixel, 15/12), avec
 * l'avancement par étape. « Continuer en arrière-plan » rend la main sans interrompre le rechargement.
 */
@Composable
fun ReloadScreen(syncState: StateFlow<SyncState>, onContinueInBackground: () -> Unit) {
    val state by syncState.collectAsStateWithLifecycle()
    val current = (state as? SyncState.Running)?.step
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler(onBack = onContinueInBackground)
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Rechargement de la playlist", style = MaterialTheme.typography.headlineSmall)
            SyncStep.entries.forEach { step ->
                val done = current != null && step.ordinal < current.ordinal
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        when {
                            done -> Icon(AppIcons.Check, contentDescription = "Terminé", tint = NuitBleutee.Accent)
                            step == current -> CircularProgressIndicator(Modifier.size(20.dp), color = NuitBleutee.Accent, strokeWidth = 2.dp)
                        }
                    }
                    Text(step.title(), color = if (done || step == current) NuitBleutee.Text else NuitBleutee.TextSecondary)
                }
            }
            (state as? SyncState.Failed)?.let { Text("Rechargement incomplet : ${it.reason}", color = MaterialTheme.colorScheme.error) }
            OutlinedButton(onClick = onContinueInBackground, modifier = Modifier.focusRequester(focus)) { Text("Continuer en arrière-plan") }
        }
    }
}
