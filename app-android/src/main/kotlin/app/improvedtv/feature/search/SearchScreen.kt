package app.improvedtv.feature.search

import app.improvedtv.ui.listPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.feature.vod.PosterRow
import app.improvedtv.feature.vod.ResumeDialog
import app.improvedtv.ui.ChannelLogo
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Recherche (téléphone et télé) : champ de saisie en haut, puis les sections « Chaînes », « Films », « Séries » (une
 * section vide n'est pas affichée) ; « Aucun résultat » si les trois sont vides. Une chaîne s'ouvre en plein écran,
 * un film demande « Reprendre à … / Depuis le début » s'il est entamé, une série ouvre ses épisodes.
 */
@Composable
fun SearchScreen(
    vm: SearchViewModel,
    onOpenChannel: (SearchItem) -> Unit,
    onPlayMovie: (PosterRow, Boolean) -> Unit,
    onOpenSeries: (PosterRow) -> Unit,
    onBack: () -> Unit,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf(ui.query) }
    var asking by remember { mutableStateOf<PosterRow?>(null) }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }

    fun open(item: SearchItem) {
        when (item.hit.kind) {
            CatalogKind.LIVE -> onOpenChannel(item)
            CatalogKind.MOVIE -> scope.launch {
                val row = vm.posterRow(item)
                val resume = row.resume
                if (resume != null && !resume.finished && resume.positionMs > 0) asking = row else onPlayMovie(row, true)
            }
            CatalogKind.SERIES -> scope.launch { onOpenSeries(vm.posterRow(item)) }
        }
    }

    TitledScreen("Rechercher", onBack) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    vm.onQuery(it)
                },
                placeholder = { Text("Chaîne, film ou série") },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (text.isNotEmpty()) {
                        IconButton(onClick = { text = ""; vm.onQuery("") }) { Icon(AppIcons.Close, contentDescription = "Effacer") }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(field),
            )
            if (ui.searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = NuitBleutee.Accent)
            if (ui.noResults) {
                Text("Aucun résultat", color = NuitBleutee.TextSecondary, modifier = Modifier.padding(24.dp))
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding()) {
                section("Chaînes", ui.channels, ::open)
                section("Films", ui.movies, ::open)
                section("Séries", ui.series, ::open)
            }
        }
    }
    asking?.let { row ->
        ResumeDialog(
            title = row.name.title,
            resume = row.resume!!,
            onResume = { asking = null; onPlayMovie(row, false) },
            onFromStart = { asking = null; onPlayMovie(row, true) },
            onDismiss = { asking = null },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: String, items: List<SearchItem>, onOpen: (SearchItem) -> Unit) {
    if (items.isEmpty()) return
    item(key = "header-$title") {
        Text(title, style = MaterialTheme.typography.titleMedium, color = NuitBleutee.TextSecondary, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
    }
    items(items, key = { "${it.hit.kind}-${it.hit.itemId}" }) { item -> ResultRow(item) { onOpen(item) } }
}

@Composable
private fun ResultRow(item: SearchItem, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) NuitBleutee.Focus else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChannelLogo(item.imageUrl, item.name.title, 48.dp)
        Text(item.name.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        item.name.quality?.let { Text(it, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.labelMedium) }
    }
}
