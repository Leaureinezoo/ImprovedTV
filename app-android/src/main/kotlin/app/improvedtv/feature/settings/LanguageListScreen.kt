package app.improvedtv.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.ui.TitledScreen

/** Langues sélectionnées : « Tout cocher », « Tout décocher », puis les langues, les cochées d'abord. */
@Composable
fun LanguageListScreen(vm: LanguagesViewModel, onBack: () -> Unit) {
    val kept by vm.kept.collectAsStateWithLifecycle()
    val available by vm.available.collectAsStateWithLifecycle()
    TitledScreen("Langues sélectionnées", onBack) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp).widthIn(max = 720.dp),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { vm.setAllKept(true) }) { Text("Tout cocher") }
                    OutlinedButton(onClick = { vm.setAllKept(false) }) { Text("Tout décocher") }
                }
            }
            items(available, key = { it.code }) { language ->
                val checked = language.code in kept
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(checked, role = Role.Checkbox) { on -> vm.setKept(if (on) kept + language.code else kept - language.code) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(language.label)
                }
            }
        }
    }
}
