package app.improvedtv.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.ui.TitledScreen
import app.improvedtv.ui.theme.AppearanceSettings
import app.improvedtv.ui.theme.NuitBleutee
import app.improvedtv.ui.theme.ThemeMode

/** Réglages > Apparence (révision 1c du 15/12) : Système (par défaut), Clair, Sombre ; appliqué tout de suite. */
@Composable
fun AppearanceScreen(settings: AppearanceSettings, onBack: () -> Unit) {
    val mode by settings.mode.collectAsStateWithLifecycle()
    TitledScreen("Apparence", onBack) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).widthIn(max = 720.dp).navigationBarsPadding().selectableGroup()) {
            ThemeMode.entries.forEach { option ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = option == mode, onClick = { settings.set(option) }, role = Role.RadioButton)
                        .padding(horizontal = 8.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    RadioButton(selected = option == mode, onClick = null)
                    Column {
                        Text(option.label, style = MaterialTheme.typography.titleMedium)
                        if (option == ThemeMode.SYSTEM) {
                            Text("Suit le thème clair ou sombre de l'appareil", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
