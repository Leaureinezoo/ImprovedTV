package app.improvedtv.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

private enum class ResetKind(val title: String, val text: String) {
    CHOICES("Effacer les choix manuels ?", "Les catégories montrées ou cachées à la main suivent de nouveau les langues."),
    DEFAULTS("Revenir aux langues par défaut ?", "Français, Anglais, États-Unis ; catégories sans langue cachées. Tes choix manuels sont gardés."),
}

/**
 * Réglages > Langues (révision du 15/12, maquette validée) : langues sélectionnées, catégories sans langue, quatre
 * listes (montrées / cachées, automatiquement / manuellement) et « Réinitialiser… ». [onBack] est appelé aussi par le
 * geste retour : c'est là que le guide est rechargé si le direct a changé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagesScreen(vm: LanguagesViewModel, onSelectLanguages: () -> Unit, onList: (CategoryList) -> Unit, onBack: () -> Unit) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    var resetMenu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<ResetKind?>(null) }
    BackHandler(onBack = onBack)
    TitledScreen("Langues", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 720.dp).navigationBarsPadding()) {
            Entry("Langues sélectionnées", summary.keptLabels.joinToString(", ").ifEmpty { "Aucune" }, onClick = onSelectLanguages)
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Catégories sans langue", style = MaterialTheme.typography.titleMedium)
                Text("« Sports », « 4K UHD », « Événements »…", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
                SingleChoiceSegmentedButtonRow {
                    listOf(true to "Montrées", false to "Cachées").forEachIndexed { index, (shown, label) ->
                        SegmentedButton(
                            selected = summary.noLanguageShown == shown,
                            onClick = { vm.setNoLanguageShown(shown) },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) { Text(label) }
                    }
                }
            }
            HorizontalDivider(color = NuitBleutee.Panel)
            CategoryList.entries.forEach { list ->
                Entry(list.title, null, count = summary.counts[list] ?: 0, onClick = { onList(list) })
            }
            TextButton(onClick = { resetMenu = true }, modifier = Modifier.padding(vertical = 8.dp)) { Text("Réinitialiser…") }
        }
    }
    if (resetMenu) {
        AlertDialog(
            onDismissRequest = { resetMenu = false },
            title = { Text("Réinitialiser") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ResetKind.entries.forEach { kind ->
                        TextButton(onClick = { resetMenu = false; confirm = kind }) {
                            Text(if (kind == ResetKind.CHOICES) "Effacer les choix manuels" else "Revenir aux langues par défaut")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { resetMenu = false }) { Text("Annuler") } },
        )
    }
    confirm?.let { kind ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(kind.title) },
            text = { Text(kind.text) },
            confirmButton = {
                TextButton(onClick = {
                    if (kind == ResetKind.CHOICES) vm.clearManualChoices() else vm.resetToDefaults()
                    confirm = null
                }) { Text("Confirmer") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun Entry(title: String, subtitle: String?, count: Int? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        count?.let { Text("%,d".format(it).replace(',', ' '), color = NuitBleutee.TextSecondary) }
        Icon(AppIcons.Forward, contentDescription = null, tint = NuitBleutee.TextSecondary)
    }
    HorizontalDivider(color = NuitBleutee.Panel)
}
