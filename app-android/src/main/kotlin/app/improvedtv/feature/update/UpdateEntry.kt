package app.improvedtv.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.feature.settings.SettingsEntry
import app.improvedtv.ui.theme.AppIcons

/** Ligne « Mises à jour » des réglages, et la fenêtre qui propose la nouvelle version. */
@Composable
fun UpdateEntry(vm: UpdateViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { UpdateEvents.failuresFlow.collect { vm.installFailed(it) } }
    val subtitle = when (val s = state) {
        UpdateState.Idle -> "Version ${vm.currentVersion} · rechercher une mise à jour"
        UpdateState.DebugBuild -> "Indisponible dans la version de test"
        UpdateState.Checking -> "Recherche…"
        UpdateState.UpToDate -> "Tu as la dernière version (${vm.currentVersion})"
        is UpdateState.Available -> "Version ${s.update.version} disponible"
        is UpdateState.Downloading -> "Téléchargement de la version ${s.version} : ${(s.progress * 100).toInt()} %"
        is UpdateState.NeedsPermission -> "Autorise ImprovedTV à installer des apps, puis touche ici pour reprendre"
        UpdateState.Installing -> "Installation : confirme sur l'écran d'Android"
        is UpdateState.Failed -> s.message
    }
    SettingsEntry(AppIcons.Refresh, "Mises à jour", subtitle) {
        when (val s = state) {
            is UpdateState.NeedsPermission -> vm.install(s.update)
            is UpdateState.Downloading, UpdateState.Installing, UpdateState.Checking, UpdateState.DebugBuild -> Unit
            else -> vm.check()
        }
    }
    (state as? UpdateState.Available)?.let { available ->
        val update = available.update
        AlertDialog(
            onDismissRequest = vm::dismiss,
            title = { Text("Version ${update.version} disponible") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tu as la version ${vm.currentVersion}. Taille : ${update.sizeBytes / 1_000_000} Mo. Tes playlists et réglages sont conservés.")
                    if (update.notes.isNotBlank()) Text(update.notes)
                }
            },
            confirmButton = { TextButton(onClick = { vm.install(update) }) { Text("Installer") } },
            dismissButton = { TextButton(onClick = vm::dismiss) { Text("Plus tard") } },
        )
    }
}
