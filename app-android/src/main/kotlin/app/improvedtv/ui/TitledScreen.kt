package app.improvedtv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.improvedtv.ui.theme.AppIcons

/**
 * Écran avec une barre de titre fixe (flèche de retour + titre) : seul le contenu défile, comme dans la plupart des
 * apps. Le retour d'Android (geste ou touche) marche aussi.
 */
@Composable
fun TitledScreen(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Retour") }
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = if (onBack == null) 16.dp else 4.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}
