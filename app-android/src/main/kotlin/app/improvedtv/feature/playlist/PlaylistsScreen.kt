package app.improvedtv.feature.playlist

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import app.improvedtv.core.playlist.SavedPlaylist
import app.improvedtv.ui.TitledScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

/**
 * Écran Playlists (révision du 15/12) : au premier lancement, après un échec de chargement, depuis Réglages.
 * Chaque playlist : son nom et son état ; un appui l'ouvre ; « Réessayer » si son chargement est incomplet.
 * [onBack] null : rien derrière (aucune playlist ouverte), le retour quitte l'app.
 */
@Composable
fun PlaylistsScreen(vm: PlaylistsViewModel, onAdd: () -> Unit, onBack: (() -> Unit)?, onOpened: () -> Unit = {}) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val pending by vm.pendingDelete.collectAsStateWithLifecycle()
    val deleting by vm.deleting.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SavedPlaylist?>(null) }
    TitledScreen("Playlists", onBack) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (rows.isEmpty()) {
            Text("Aucune playlist pour l'instant.", color = NuitBleutee.TextSecondary, modifier = Modifier.padding(8.dp))
        }
        LazyColumn(Modifier.weight(1f, fill = rows.isNotEmpty()).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(rows, key = { it.id }) { row ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        vm.open(row.id)
                        onOpened()
                    }.padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (row.active) {
                        Icon(AppIcons.Check, contentDescription = "Active", tint = NuitBleutee.Accent)
                    } else {
                        androidx.compose.foundation.layout.Spacer(Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(row.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (row.id in deleting) "Suppression… (après le rechargement en cours)" else row.status,
                            color = if (row.incomplete) MaterialTheme.colorScheme.error else NuitBleutee.TextSecondary,
                        )
                    }
                    if (row.incomplete) TextButton(onClick = { vm.retry(row.id) }) { Text("Réessayer") }
                    IconButton(onClick = { editing = playlists.firstOrNull { it.id == row.id } }) {
                        Icon(AppIcons.Edit, contentDescription = "Modifier ${row.name}")
                    }
                    IconButton(onClick = { vm.requestDelete(row.id) }) { Icon(AppIcons.Delete, contentDescription = "Supprimer ${row.name}") }
                }
            }
        }
        Button(onClick = onAdd) {
            Icon(AppIcons.Add, contentDescription = null)
            Text("Ajouter une playlist", Modifier.padding(start = 8.dp))
        }
    }
    }
    pending?.let { p ->
        AlertDialog(
            onDismissRequest = vm::cancelDelete,
            title = { Text("Supprimer « ${p.name} » ?") },
            text = { Text("Son catalogue, son guide, ses favoris et ses reprises de lecture seront effacés.") },
            confirmButton = { TextButton(onClick = vm::confirmDelete) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = vm::cancelDelete) { Text("Annuler") } },
        )
    }
    editing?.let { p ->
        var password by remember(p.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Mot de passe de « ${p.name} »") },
            text = {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Nouveau mot de passe") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.semantics { contentType = ContentType.Password },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.updatePassword(p.id, password)
                    editing = null
                }, enabled = password.isNotEmpty()) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Annuler") } },
        )
    }
}
