package app.improvedtv.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.TvButtons
import app.improvedtv.ui.theme.NuitBleutee

enum class TvTab(val label: String) { LIVE("Direct"), MOVIES("Films"), SERIES("Séries") }

/**
 * Accueil télé : barre du haut (onglets Direct, Films, Séries, loupe, engrenage) et contenu de l'onglet choisi.
 * Un onglet s'ouvre avec OK (pas au simple passage du focus : traverser la barre ne doit pas couper l'aperçu).
 * Rien au-dessus ni à gauche de la barre : « haut » et « gauche » (sur Direct) y sont bloqués pour que le focus ne
 * disparaisse pas.
 */
@Composable
fun TvHome(tab: TvTab, onTab: (TvTab) -> Unit, onSearch: () -> Unit, onOpenSettings: () -> Unit, content: @Composable (TvTab) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvTab.entries.forEach { entry ->
                Surface(
                    onClick = { onTab(entry) },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (entry == tab) NuitBleutee.Selected else NuitBleutee.Background,
                        focusedContainerColor = NuitBleutee.Focus,
                    ),
                    // « gauche » sur le premier onglet ne mène nulle part (sinon le focus saute dans la page).
                    modifier = Modifier.focusProperties {
                        up = FocusRequester.Cancel
                        if (entry == TvTab.entries.first()) left = FocusRequester.Cancel
                    },
                ) {
                    Text(entry.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSearch, colors = TvButtons.iconColors(), modifier = Modifier.focusProperties { up = FocusRequester.Cancel }) {
                Icon(AppIcons.Search, contentDescription = "Rechercher")
            }
            IconButton(onClick = onOpenSettings, colors = TvButtons.iconColors(), modifier = Modifier.focusProperties { up = FocusRequester.Cancel; right = FocusRequester.Cancel }) {
                Icon(AppIcons.Settings, contentDescription = "Réglages")
            }
        }
        Box(Modifier.weight(1f).padding(top = 12.dp)) { content(tab) }
    }
}
