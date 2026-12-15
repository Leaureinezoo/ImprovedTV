package app.improvedtv.feature.vod.phone

import app.improvedtv.ui.listPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.feature.vod.PosterRow
import app.improvedtv.feature.vod.ResumeDialog
import app.improvedtv.feature.vod.VodCategory
import app.improvedtv.feature.vod.VodViewModel
import app.improvedtv.player.NowPlaying
import app.improvedtv.ui.Poster
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

fun VodCategory.label(): String = when (this) {
    VodCategory.Resume -> "Reprendre"
    VodCategory.Recent -> "Ajoutés récemment"
    is VodCategory.Normal -> view.name
    is VodCategory.ToSort -> "À trier ($count)"
}

/**
 * Onglet Films ou Séries du téléphone (spec 1c, version A) : catégories dans un sélecteur (Reprendre, Ajoutés
 * récemment, montrées, À trier), grille d'affiches. Un film commencé demande « Reprendre à … / Depuis le début ».
 */
@Composable
fun VodPhoneScreen(vm: VodViewModel, onPlay: (NowPlaying) -> Unit, onOpenSeries: (PosterRow) -> Unit, onMessage: (String) -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var asking by remember { mutableStateOf<PosterRow?>(null) }

    fun play(row: PosterRow, fromStart: Boolean) {
        scope.launch {
            vm.nowPlayingMovie(row, fromStart)?.let(onPlay) ?: onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
        }
    }

    fun open(row: PosterRow) {
        val resume = row.resume
        when {
            vm.kind == CatalogKind.SERIES -> onOpenSeries(row)
            resume != null && !resume.finished && resume.positionMs > 0 -> asking = row
            else -> play(row, fromStart = true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        VodCategorySelector(categories, selected, vm::select, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (selected is VodCategory.ToSort) {
            ToSortList(vm)
        } else {
            val posters = vm.posters.collectAsLazyPagingItems()
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
                contentPadding = listPadding(horizontal = 12.dp, top = 12.dp, bottomExtra = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(posters.itemCount, key = posters.itemKey { it.item.id }) { index ->
                    posters[index]?.let { row -> Poster(row, Modifier.clickable { open(row) }) }
                }
            }
        }
    }
    asking?.let { row ->
        ResumeDialog(
            title = row.name.title,
            resume = row.resume!!,
            onResume = { asking = null; play(row, fromStart = false) },
            onFromStart = { asking = null; play(row, fromStart = true) },
            onDismiss = { asking = null },
        )
    }
}

@Composable
private fun VodCategorySelector(categories: List<VodCategory>, selected: VodCategory?, onSelect: (VodCategory) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Row(modifier) {
        FilledTonalButton(onClick = { open = true }) {
            Text(selected?.label() ?: "Catégories", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(AppIcons.Expand, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 480.dp)) {
            categories.forEach { category ->
                DropdownMenuItem(text = { Text(category.label()) }, onClick = { open = false; onSelect(category) })
            }
        }
    }
}

@Composable
private fun ToSortList(vm: VodViewModel) {
    val toSort by vm.toSortCategories.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding()) {
        item {
            Text(
                "Langue non reconnue : ouvre une catégorie pour la parcourir, puis montre-la ou cache-la.",
                color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp),
            )
        }
        items(toSort, key = { it.id }) { category ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.select(VodCategory.Normal(category)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(category.name, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.decide(category.id, true) }) { Text("Montrer") }
                OutlinedButton(onClick = { vm.decide(category.id, false) }) { Text("Cacher") }
            }
        }
    }
}
