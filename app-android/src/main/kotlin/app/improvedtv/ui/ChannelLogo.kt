package app.improvedtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlin.math.abs

/** Initiales et couleur de la tuile qui remplace un logo absent ou introuvable. */
object Initials {
    fun of(title: String): String {
        val words = title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return "?"
        if (words.size == 1) {
            val word = words.single()
            return if (word.length <= 3) word.uppercase() else word.filter { it.isLetterOrDigit() }.take(2).uppercase()
        }
        return words.take(2).joinToString("") { it.first().uppercase() }
    }

    fun colorIndex(title: String): Int = abs(title.trim().lowercase().hashCode()) % TILE_COLORS.size

    val TILE_COLORS = listOf(
        Color(0xFF3B5B92), Color(0xFF7A4E8C), Color(0xFF2F7D6D), Color(0xFF9A5B3C),
        Color(0xFF4F6D3A), Color(0xFF8C3F55), Color(0xFF3F6E8C), Color(0xFF6B5B3E),
    )
}

/** Logo de la chaîne (mis en cache par Coil, chargé à la taille affichée), sinon tuile de couleur avec les initiales. */
@Composable
fun ChannelLogo(url: String?, title: String, size: Dp, modifier: Modifier = Modifier) {
    var failed by remember(url) { mutableStateOf(url.isNullOrBlank()) }
    val shape = RoundedCornerShape(size / 5)
    if (failed) {
        Box(
            modifier.size(size).clip(shape).background(Initials.TILE_COLORS[Initials.colorIndex(title)]),
            contentAlignment = Alignment.Center,
        ) {
            Text(Initials.of(title), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.32f).sp, maxLines = 1)
        }
    } else {
        val px = with(LocalDensity.current) { size.roundToPx() }
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).size(px).build(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onError = { failed = true },
            modifier = modifier.size(size).clip(shape),
        )
    }
}
