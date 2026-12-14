package app.improvedtv.feature.live.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.Text
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.feature.live.phone.label
import app.improvedtv.ui.theme.AppIcons

/** Colonne de gauche : Favoris, catégories montrées, « À trier (n) ». Le focus sur une catégorie l'affiche aussitôt. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CategoryColumn(
    categories: List<LiveCategory>,
    selected: LiveCategory?,
    onSelect: (LiveCategory) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier.focusRequester(focusRequester).focusRestorer(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(categories, key = { it.label() + it.hashCode() }) { category ->
            ListItem(
                selected = category == selected,
                onClick = { onSelect(category) },
                headlineContent = { Text(category.label(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = if (category == LiveCategory.Favorites) ({ Icon(AppIcons.Star, contentDescription = null) }) else null,
                modifier = Modifier.onFocusChanged { if (it.isFocused && category != selected) onSelect(category) },
            )
        }
    }
}
