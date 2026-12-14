package app.improvedtv.feature.settings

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
import app.improvedtv.feature.playlist.label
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
    onRefreshNow: () -> Unit,
    onBack: () -> Unit,
) {
    val sync by syncState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(16.dp).widthIn(max = 720.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Retour") }
            Text("Réglages", style = MaterialTheme.typography.headlineSmall)
        }
        SettingsEntry(AppIcons.List, "Playlists", "Ajouter, choisir l'active, modifier, supprimer", onPlaylists)
        SettingsEntry(AppIcons.Info, "Langues", "Langues gardées, catégories à trier et masquées", onLanguages)
        SettingsEntry(AppIcons.Play, "Lecteur", "Aperçu, calage de cadence, format du direct", onPlayer)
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
    }
}

@Composable
private fun SettingsEntry(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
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
