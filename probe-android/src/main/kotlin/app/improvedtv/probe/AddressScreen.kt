package app.improvedtv.probe

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun AddressScreen(
    vm: ProbeViewModel,
    version: String,
    crashReport: String?,
    onClearCrashReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("ImprovedTV — sonde de faisabilité · v$version")
        OutlinedTextField(
            value = vm.address,
            onValueChange = vm::onAddressChanged,
            label = { Text("Adresse du serveur ou de la playlist") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = vm.username,
            onValueChange = { vm.username = it },
            label = { Text("Identifiant") },
            singleLine = true,
            // Indique aux gestionnaires de mots de passe (Bitwarden…) où écrire l'identifiant.
            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
        )
        OutlinedTextField(
            value = vm.password,
            onValueChange = { vm.password = it },
            label = { Text("Mot de passe") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
        )
        Button(onClick = vm::connect, enabled = !vm.busy) { Text("Connexion") }
        if (vm.status.isNotEmpty()) Text(vm.status)
        if (crashReport != null) {
            Text("Diagnostic de la dernière fermeture :", style = MaterialTheme.typography.titleSmall)
            Text(crashReport, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onClearCrashReport) { Text("Effacer le diagnostic") }
        }
    }
}
