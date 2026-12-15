package app.improvedtv.feature.vod.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.feature.vod.PosterRow
import app.improvedtv.feature.vod.ResumeDialog
import app.improvedtv.feature.vod.VodCategory
import app.improvedtv.feature.vod.VodViewModel
import app.improvedtv.feature.vod.phone.label
import app.improvedtv.player.NowPlaying
import app.improvedtv.ui.Poster
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Films ou séries sur télé (spec 1c, version A) : catégories à gauche (Reprendre, Ajoutés récemment, montrées,
 * À trier ; une catégorie s'affiche dès qu'elle reçoit le focus), grille d'affiches à droite. En ouvrant l'onglet, le
 * focus va sur la première affiche.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VodTvScreen(vm: VodViewModel, onPlay: (NowPlaying) -> Unit, onOpenSeries: (PosterRow) -> Unit, onMessage: (String) -> Unit, onBack: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var asking by remember { mutableStateOf<PosterRow?>(null) }
    var initialFocus by remember { mutableStateOf(true) }
    val gridFocus = remember { FocusRequester() }
    val categoriesFocus = remember { FocusRequester() }
    var contentHasFocus by remember { mutableStateOf(false) }

    // Retour : de la grille (ou de « À trier ») aux catégories, puis des catégories à l'onglet Direct ; jamais hors de l'app.
    BackHandler {
        if (contentHasFocus) runCatching { categoriesFocus.requestFocus() } else onBack()
    }

    fun play(row: PosterRow, fromStart: Boolean) {
        scope.launch { vm.nowPlayingMovie(row, fromStart)?.let(onPlay) ?: onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.") }
    }

    fun open(row: PosterRow) {
        val resume = row.resume
        when {
            vm.kind == CatalogKind.SERIES -> onOpenSeries(row)
            resume != null && !resume.finished && resume.positionMs > 0 -> asking = row
            else -> play(row, fromStart = true)
        }
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LazyColumn(
            Modifier.weight(0.24f).fillMaxHeight().focusRequester(categoriesFocus).focusRestorer(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(categories, key = { it.label() + it.hashCode() }) { category ->
                ListItem(
                    selected = category == selected,
                    onClick = { vm.select(category) },
                    headlineContent = { Text(category.label(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.onFocusChanged { if (it.isFocused && category != selected) vm.select(category) },
                )
            }
        }
        if (selected is VodCategory.ToSort) {
            ToSortColumn(vm, Modifier.weight(0.76f).fillMaxHeight().onFocusChanged { contentHasFocus = it.hasFocus })
        } else {
            val posters = vm.posters.collectAsLazyPagingItems()
            val firstId = if (posters.itemCount > 0) posters.peek(0)?.item?.id else null
            LaunchedEffect(firstId) {
                if (firstId != null && initialFocus) {
                    runCatching { gridFocus.requestFocus() }
                    initialFocus = false
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.weight(0.76f).fillMaxHeight().focusRequester(gridFocus).focusRestorer()
                    .onFocusChanged { contentHasFocus = it.hasFocus },
            ) {
                items(posters.itemCount, key = posters.itemKey { it.item.id }) { index ->
                    val row = posters[index] ?: return@items
                    Surface(
                        onClick = { open(row) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = NuitBleutee.Focus),
                        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, NuitBleutee.FocusOutline))),
                    ) {
                        Poster(row, Modifier.padding(6.dp), widthPx = 360)
                    }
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
private fun ToSortColumn(vm: VodViewModel, modifier: Modifier) {
    val toSort by vm.toSortCategories.collectAsStateWithLifecycle()
    LazyColumn(modifier, contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Text("Langue non reconnue : OK pour parcourir la catégorie, puis Montrer ou Cacher.", color = NuitBleutee.TextSecondary, modifier = Modifier.padding(8.dp)) }
        items(toSort, key = { it.id }) { category ->
            Column(Modifier.padding(vertical = 4.dp)) {
                ListItem(selected = false, onClick = { vm.select(VodCategory.Normal(category)) }, headlineContent = { Text(category.name) })
                Row(Modifier.padding(start = 16.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.decide(category.id, true) }) { Text("Montrer") }
                    Button(onClick = { vm.decide(category.id, false) }) { Text("Cacher") }
                }
            }
        }
    }
}
