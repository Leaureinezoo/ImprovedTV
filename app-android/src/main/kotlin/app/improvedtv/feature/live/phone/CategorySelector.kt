package app.improvedtv.feature.live.phone

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.ui.theme.AppIcons

fun LiveCategory.label(): String = when (this) {
    LiveCategory.Favorites -> "Favoris"
    is LiveCategory.Normal -> view.name
    is LiveCategory.ToSort -> "À trier ($count)"
}

/** Choix de la catégorie du direct (Favoris en tête, « À trier » en bas). */
@Composable
fun CategorySelector(categories: List<LiveCategory>, selected: LiveCategory?, onSelect: (LiveCategory) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Row(modifier) {
        FilledTonalButton(onClick = { open = true }) {
            Text(selected?.label() ?: "Catégories", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(AppIcons.Expand, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 480.dp)) {
            categories.forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.label()) },
                    leadingIcon = if (category == LiveCategory.Favorites) ({ Icon(AppIcons.Star, null) }) else null,
                    onClick = {
                        open = false
                        onSelect(category)
                    },
                )
            }
        }
    }
}
