package app.improvedtv.feature.remote

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.NuitBleutee
import io.nayuki.qrcodegen.QrCode

/**
 * Gestion à distance (conception du 16/12) : identifiant et code de l'appareil, code QR vers la page de gestion,
 * changer le code, désactiver. [firstLaunch] : écran « Ajouter à distance » du premier lancement (active tout de suite).
 */
@Composable
fun RemoteScreen(vm: RemoteViewModel, firstLaunch: Boolean, onBack: (() -> Unit)?, onType: (() -> Unit)? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    var confirmDisable by remember { mutableStateOf(false) }
    val identity = state.identity.takeIf { state.enabled }
    LaunchedEffect(firstLaunch) { if (firstLaunch && !state.enabled) vm.enable() }
    LaunchedEffect(Unit) { vm.pollWhileVisible() }
    if (onBack != null) BackHandler(onBack = onBack)
    TitledScreen(if (firstLaunch) "Ajouter à distance" else "Gestion à distance", onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).widthIn(max = 720.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (identity != null) {
                Text(
                    "Depuis un téléphone ou un ordinateur, scanne le code ou ouvre la page de gestion et saisis l’identifiant et le code. " +
                        "Les playlists ajoutées là-bas arrivent ici en quelques secondes.",
                    color = NuitBleutee.TextSecondary,
                )
                Text("Identifiant : ${identity.id}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
                Text("Code : ${vm.formatCode(identity.code)}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
                QrImage(vm.pageUrl(identity), Modifier.size(240.dp).testTag("remoteQr"))
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!firstLaunch) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = vm::changeCode, enabled = !busy) { Text("Changer le code") }
                        TextButton(onClick = { confirmDisable = true }, enabled = !busy) { Text("Désactiver") }
                    }
                }
            } else {
                Text(
                    if (state.configured) "Désactivée. Une fois activée, les playlists de cet appareil se gèrent depuis un téléphone ou un ordinateur."
                    else "Le service de gestion à distance n'est pas encore en ligne.",
                    color = NuitBleutee.TextSecondary,
                )
                if (state.configured) Button(onClick = vm::enable, enabled = !busy) { Text("Activer") }
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            onType?.let { OutlinedButton(onClick = it) { Text("Saisir l’adresse ici") } }
        }
    }
    if (confirmDisable) {
        AlertDialog(
            onDismissRequest = { confirmDisable = false },
            title = { Text("Désactiver la gestion à distance ?") },
            text = { Text("Les playlists restent sur l’appareil ; leur copie chiffrée est effacée du service.") },
            confirmButton = { TextButton(onClick = { confirmDisable = false; vm.disable() }) { Text("Désactiver") } },
            dismissButton = { TextButton(onClick = { confirmDisable = false }) { Text("Annuler") } },
        )
    }
}

/** Code QR dessiné module par module, sur fond blanc (lisible quel que soit le thème). */
@Composable
private fun QrImage(text: String, modifier: Modifier) {
    val qr = remember(text) { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }
    Canvas(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White).padding(12.dp)) {
        val cell = size.minDimension / qr.size
        for (y in 0 until qr.size) for (x in 0 until qr.size) {
            if (qr.getModule(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell, cell))
        }
    }
}
