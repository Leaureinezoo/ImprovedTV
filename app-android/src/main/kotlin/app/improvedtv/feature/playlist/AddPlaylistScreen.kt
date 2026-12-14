package app.improvedtv.feature.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.R
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

/**
 * Formulaire d'ajout (téléphone et télé). Coller l'adresse complète de la playlist remplit les autres champs.
 * Identifiant et mot de passe portent leur type pour les gestionnaires de mots de passe (Bitwarden…).
 */
@Composable
fun AddPlaylistScreen(vm: AddPlaylistViewModel, onBack: (() -> Unit)? = null) {
    val status by vm.status.collectAsStateWithLifecycle()
    when (val s = status) {
        AddStatus.Checking -> SyncProgressScreen("Vérification du compte…")
        is AddStatus.Loading -> SyncProgressScreen(s.step)
        else -> AddPlaylistForm(vm, (s as? AddStatus.Rejected)?.message, onBack)
    }
}

@Composable
private fun AddPlaylistForm(vm: AddPlaylistViewModel, problem: String?, onBack: (() -> Unit)?) {
    val form by vm.form.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Retour") }
            }
            Text(stringResource(R.string.add_playlist), style = MaterialTheme.typography.headlineSmall)
            Text(
                "Colle l'adresse de ta playlist Xtream, ou saisis le serveur, l'identifiant et le mot de passe.",
                color = NuitBleutee.TextSecondary,
            )
            OutlinedTextField(
                value = form.address,
                onValueChange = vm::onAddress,
                label = { Text("Adresse du serveur ou de la playlist") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.username,
                onValueChange = vm::onUsername,
                label = { Text("Identifiant") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
            )
            OutlinedTextField(
                value = form.password,
                onValueChange = vm::onPassword,
                label = { Text("Mot de passe") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
            )
            OutlinedTextField(
                value = form.name,
                onValueChange = vm::onName,
                label = { Text("Nom (facultatif)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
            Button(onClick = vm::submit, modifier = Modifier.fillMaxWidth()) { Text("Se connecter") }
        }
    }
}
