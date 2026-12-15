package app.improvedtv.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.language.Visibility
import app.improvedtv.core.language.VisibilitySource
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee

private val KINDS = listOf(CatalogKind.LIVE to "Direct", CatalogKind.MOVIE to "Films", CatalogKind.SERIES to "Séries")

/**
 * Une des quatre listes : recherche, onglets Direct / Films / Séries, langue ou « sans langue » sous le nom, et
 * « Montrer » / « Cacher » (liste automatique) ou « Annuler » avec « serait montrée / cachée » (liste manuelle).
 */
@Composable
fun CategoryListScreen(vm: LanguagesViewModel, list: CategoryList, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) }
    val kind = KINDS[tab].first
    val entries by remember(list, kind, query) { vm.categories(list, kind, query) }.collectAsStateWithLifecycle(emptyList())
    val counts = KINDS.map { (k, _) -> remember(list, k) { vm.categories(list, k, "") }.collectAsStateWithLifecycle(emptyList()).value.size }
    TitledScreen(list.title, onBack) {
        Column(Modifier.fillMaxSize().widthIn(max = 720.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Rechercher une catégorie") },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PrimaryTabRow(selectedTabIndex = tab) {
                KINDS.forEachIndexed { index, (_, label) ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text("$label (${counts[index]})") })
                }
            }
            if (entries.isEmpty()) {
                Text(
                    if (query.isBlank()) "Aucune catégorie ici." else "Aucune catégorie ne correspond.",
                    color = NuitBleutee.TextSecondary,
                    modifier = Modifier.padding(24.dp),
                )
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 48.dp)) {
                items(entries, key = { it.kind.name + it.view.id }) { entry -> CategoryRow(vm, entry) }
            }
        }
    }
}

@Composable
private fun CategoryRow(vm: LanguagesViewModel, entry: CategoryEntry) {
    val language = vm.languageLabel(entry.view.language) ?: "sans langue"
    val detail = if (entry.source == VisibilitySource.MANUAL) {
        "$language · " + if (entry.automatic == Visibility.SHOWN) "serait montrée" else "serait cachée"
    } else {
        language
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.view.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        if (entry.source == VisibilitySource.MANUAL) {
            OutlinedButton(onClick = { vm.cancel(entry) }) { Text("Annuler") }
        } else {
            OutlinedButton(onClick = { vm.toggle(entry) }) { Text(if (entry.visibility == Visibility.SHOWN) "Cacher" else "Montrer") }
        }
    }
}
