package app.improvedtv.feature.settings

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.core.sync.SyncState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.improvedtv.feature.playlist.label
import app.improvedtv.ui.TitledScreen
import app.improvedtv.feature.update.UpdateEntry
import app.improvedtv.feature.update.UpdateViewModel
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.flow.StateFlow

/** Réglages (engrenage) : Playlists, Langues, Lecteur, Recharger maintenant (spec 1c). */
@Composable
fun SettingsScreen(
    syncState: StateFlow<SyncState>,
    onPlaylists: () -> Unit,
    onLanguages: () -> Unit,
    onPlayer: () -> Unit,
    themeLabel: String,
    onAppearance: () -> Unit,
    onRemote: () -> Unit,
    onRefreshNow: () -> Unit,
    update: UpdateViewModel,
    onBack: () -> Unit,
) {
    val sync by syncState.collectAsStateWithLifecycle()
    TitledScreen("Réglages", onBack) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 720.dp).navigationBarsPadding()) {
        SettingsEntry(AppIcons.List, "Playlists", "Ajouter, choisir l'active, modifier, supprimer", onPlaylists)
        SettingsEntry(AppIcons.Lock, "Gestion à distance", "Gérer les playlists depuis un téléphone ou un ordinateur", onRemote)
        SettingsEntry(AppIcons.Info, "Langues", "Langues sélectionnées, catégories montrées ou cachées", onLanguages)
        SettingsEntry(AppIcons.Play, "Lecteur", "Aperçu, calage de cadence, format du direct", onPlayer)
        SettingsEntry(AppIcons.Theme, "Apparence", "Thème : $themeLabel", onAppearance)
        val refreshing = sync as? SyncState.Running
        SettingsEntry(
            AppIcons.Refresh,
            "Recharger maintenant",
            when {
                refreshing != null -> refreshing.step.label()
                sync is SyncState.Failed -> "Dernier rechargement incomplet : ${(sync as SyncState.Failed).reason}"
                else -> "Chaînes, guide TV, films et séries"
            },
            onClick = { if (refreshing == null) onRefreshNow() },
        )
        UpdateEntry(update)
        Text("ImprovedTV · Version ${appVersion()}", color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 24.dp))
    }
    }
}

/** Version installée (celle du fichier de l'app, pas une valeur recopiée). */
@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?" }
}

@Composable
internal fun SettingsEntry(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = NuitBleutee.Accent)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = NuitBleutee.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
    HorizontalDivider(color = NuitBleutee.Panel)
}
