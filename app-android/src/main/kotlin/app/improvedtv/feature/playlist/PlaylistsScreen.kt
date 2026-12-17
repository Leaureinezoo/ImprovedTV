package app.improvedtv.feature.playlist

import app.improvedtv.core.session.EditResult
import app.improvedtv.core.session.PlaylistEdit
import androidx.compose.material3.OutlinedButton
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import app.improvedtv.security.PinSetupScreen
import app.improvedtv.security.PinScreen
import app.improvedtv.core.playlist.ProtectionLevel
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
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
fun PlaylistsScreen(vm: PlaylistsViewModel, onAdd: () -> Unit, onBack: (() -> Unit)?, onOpened: () -> Unit = {}, onRemote: (() -> Unit)? = null) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val pending by vm.pendingDelete.collectAsStateWithLifecycle()
    val deleting by vm.deleting.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SavedPlaylist?>(null) }
    // Playlist protégée : le code est demandé avant de la modifier (révision du 15/12) ; il est gardé pour la modification.
    var gate by remember { mutableStateOf<SavedPlaylist?>(null) }
    var currentPin by remember { mutableStateOf<String?>(null) }
    var settingUp by remember { mutableStateOf<Pair<SavedPlaylist, ProtectionLevel>?>(null) }
    // Retour système (geste, télécommande) : comme la flèche (relecture finale I4).
    BackHandler(enabled = onBack != null) { onBack?.invoke() }
    TitledScreen("Playlists", onBack) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (rows.isEmpty()) {
            Text("Aucune playlist pour l'instant.", color = NuitBleutee.TextSecondary, modifier = Modifier.padding(8.dp))
        }
        LazyColumn(Modifier.weight(1f, fill = rows.isNotEmpty()).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(rows, key = { it.id }) { row ->
                // La zone « ouvrir » et les boutons sont voisins : au pavé directionnel (télé), droite passe de l'une
                // aux autres (un bouton dans une zone cliquable ne reçoit jamais le focus, relecture finale I5).
                Row(
                    Modifier.fillMaxWidth().padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        Modifier.weight(1f).clickable {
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(row.name, style = MaterialTheme.typography.titleMedium)
                            if (row.protection != ProtectionLevel.NONE) {
                                Icon(AppIcons.Lock, contentDescription = "Protégée", tint = NuitBleutee.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(
                            if (row.id in deleting) "Suppression… (après le rechargement en cours)" else row.status,
                            color = if (row.incomplete) MaterialTheme.colorScheme.error else NuitBleutee.TextSecondary,
                        )
                    }
                    }
                    if (row.incomplete) TextButton(onClick = { vm.retry(row.id) }) { Text("Réessayer") }
                    IconButton(onClick = {
                        val target = playlists.firstOrNull { it.id == row.id }
                        if (target?.protection == ProtectionLevel.NONE) {
                            currentPin = null
                            editing = target
                        } else {
                            gate = target
                        }
                    }) {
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
        // Premier lancement (surtout sur télé, où saisir une adresse à la télécommande est pénible) : depuis un téléphone.
        if (onRemote != null && rows.isEmpty()) {
            OutlinedButton(onClick = onRemote) { Text("Ajouter à distance (depuis un téléphone)") }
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
    gate?.let { p ->
        Dialog(onDismissRequest = { gate = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PinScreen(
                title = p.name,
                subtitle = "Entre le code pour modifier cette playlist",
                onSubmit = { pin -> vm.checkPin(p.id, pin) },
                onSuccess = { pin ->
                    currentPin = pin
                    gate = null
                    editing = p
                },
                onCancel = { gate = null },
            )
        }
    }
    settingUp?.let { (p, level) ->
        Dialog(onDismissRequest = { settingUp = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PinSetupScreen(
                title = p.name,
                onDone = { pin ->
                    vm.protect(p.id, level, pin)
                    settingUp = null
                },
                onCancel = { settingUp = null },
            )
        }
    }
    editing?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        var address by remember(p.id) { mutableStateOf(p.server.baseUrl) }
        var username by remember(p.id) { mutableStateOf(p.username) }
        var password by remember(p.id) { mutableStateOf("") }
        var level by remember(p.id) { mutableStateOf(p.protection) }
        var error by remember(p.id) { mutableStateOf<String?>(null) }
        var saving by remember(p.id) { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { if (!saving) editing = null },
            title = { Text("Modifier « ${p.name} »") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it; error = null }, label = { Text("Nom") }, singleLine = true)
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it; error = null },
                        label = { Text("Adresse du serveur") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it; error = null },
                        label = { Text("Identifiant") },
                        singleLine = true,
                        modifier = Modifier.semantics { contentType = ContentType.Username },
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = null },
                        label = { Text("Mot de passe (laisser vide pour le garder)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.semantics { contentType = ContentType.Password },
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("Protection par un code", style = MaterialTheme.typography.titleSmall)
                    PROTECTION_CHOICES.forEach { (choice, label, hint) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = level == choice, onClick = { level = choice }, role = Role.RadioButton),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(selected = level == choice, onClick = null)
                            Column {
                                Text(label)
                                Text(hint, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    saving = true
                    scope.launch {
                        // Nom, adresse, identifiant, mot de passe : compte vérifié s'il change (révision du 15/12, Pixel).
                        when (val result = vm.save(p.id, PlaylistEdit(name, address, username, password))) {
                            is EditResult.Rejected -> error = result.message
                            EditResult.Saved -> {
                                val pin = currentPin
                                when {
                                    level == p.protection -> Unit
                                    level == ProtectionLevel.NONE && pin != null -> vm.unprotect(p.id, pin)
                                    p.protection == ProtectionLevel.NONE -> settingUp = p.copy(name = name.trim()) to level // nouveau code, saisi deux fois
                                    pin != null -> vm.protect(p.id, level, pin) // autre niveau, même code
                                }
                                editing = null
                                currentPin = null
                            }
                        }
                        saving = false
                    }
                }) { Text(if (saving) "Vérification…" else "Enregistrer") }
            },
            dismissButton = {
                TextButton(onClick = {
                    editing = null
                    currentPin = null
                }) { Text("Annuler") }
            },
        )
    }
}

private val PROTECTION_CHOICES = listOf(
    Triple(ProtectionLevel.NONE, "Aucune", "Tout le monde peut l'ouvrir et la modifier"),
    Triple(ProtectionLevel.PROTECTED, "Protégée", "Code demandé pour la modifier ; seul son nom est visible"),
    Triple(ProtectionLevel.PARENTAL, "Contrôle parental", "Code demandé à chaque accès"),
)
