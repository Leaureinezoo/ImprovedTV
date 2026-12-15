package app.improvedtv.player

import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Fin d'un épisode (spec 1c, « épisode suivant proposé automatiquement ») : compte à rebours de [seconds] s, visible
 * et annulable ; « Lire maintenant » ou la fin du compte lance le suivant, « Annuler » ou retour l'empêche. Le compte
 * s'arrête quand l'app n'est plus au premier plan.
 */
@Composable
fun NextEpisodeOverlay(label: String, onPlayNow: () -> Unit, onCancel: () -> Unit, seconds: Int = 10) {
    var remaining by remember { mutableIntStateOf(seconds) }
    val focus = remember { FocusRequester() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        // Le compte ne tourne que quand l'app est au premier plan : l'épisode suivant ne démarre jamais caché.
        while (remaining > 0) {
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            delay(1_000)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) remaining--
        }
        onPlayNow()
    }
    BackHandler(onBack = onCancel)
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).safeDrawingPadding()) {
        Column(Modifier.align(Alignment.BottomEnd).padding(32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Épisode suivant dans $remaining s", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text(label, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onPlayNow, modifier = Modifier.focusRequester(focus)) { Text("Lire maintenant") }
                OutlinedButton(onClick = onCancel) { Text("Annuler") }
            }
        }
    }
}
