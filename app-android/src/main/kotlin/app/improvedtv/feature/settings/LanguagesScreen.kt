package app.improvedtv.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

private fun CatalogKind.label() = when (this) {
    CatalogKind.LIVE -> "Direct"
    CatalogKind.MOVIE -> "Films"
    CatalogKind.SERIES -> "Séries"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguagesScreen(vm: LanguagesViewModel, onBack: () -> Unit) {
    val kept by vm.kept.collectAsStateWithLifecycle()
    val available by vm.available.collectAsStateWithLifecycle()
    val toSort by vm.toSort.collectAsStateWithLifecycle()
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Retour") }
                Text("Langues", style = MaterialTheme.typography.headlineSmall)
            }
        }
        item { Section("Langues gardées", "Les catégories dans ces langues sont montrées ; les autres sont masquées.") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEach { language ->
                    val on = language.code in kept
                    FilterChip(
                        selected = on,
                        onClick = { vm.setKept(if (on) kept - language.code else kept + language.code) },
                        label = { Text(language.label) },
                    )
                }
            }
        }
        item { Section("À trier (${toSort.size})", "Langue non reconnue : à montrer ou à cacher.") }
        items(toSort, key = { "s-${it.kind}-${it.view.id}" }) { entry ->
            DecisionRow(entry) {
                OutlinedButton(onClick = { vm.show(entry.kind, entry.view.id) }) { Text("Montrer") }
                OutlinedButton(onClick = { vm.hide(entry.kind, entry.view.id) }) { Text("Cacher") }
            }
        }
        item { Section("Masquées (${hidden.size})", "Pour rattraper une catégorie cachée à tort.") }
        items(hidden, key = { "h-${it.kind}-${it.view.id}" }) { entry ->
            DecisionRow(entry) {
                OutlinedButton(onClick = { vm.show(entry.kind, entry.view.id) }) { Text("Montrer") }
                if (entry.view.userDecision == false) OutlinedButton(onClick = { vm.reset(entry.kind, entry.view.id) }) { Text("Automatique") }
            }
        }
    }
}

@Composable
private fun Section(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
    Text(subtitle, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun DecisionRow(entry: CategoryEntry, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${entry.view.name}  ·  ${entry.kind.label()}", modifier = Modifier.weight(1f))
        actions()
    }
}
