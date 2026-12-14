package app.improvedtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.AppContainer
import app.improvedtv.R
import app.improvedtv.feature.playlist.AddPlaylistScreen
import app.improvedtv.feature.playlist.AddPlaylistViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import app.improvedtv.ui.theme.ImprovedTvTheme
import app.improvedtv.ui.theme.ImprovedTvTvTheme
import app.improvedtv.ui.theme.NuitBleutee

/** Racine de l'interface : premier lancement tant qu'aucune playlist n'est active, sinon le direct. */
@Composable
fun Root(container: AppContainer, television: Boolean) {
    val theme: @Composable (@Composable () -> Unit) -> Unit = if (television) { c -> ImprovedTvTvTheme(c) } else { c -> ImprovedTvTheme(c) }
    theme {
        Box(Modifier.fillMaxSize().background(NuitBleutee.Background).safeDrawingPadding()) {
            val playlists by container.playlistsState.collectAsStateWithLifecycle()
            val loaded = playlists ?: return@Box // lecture en cours : fond seul, sans clignotement
            if (loaded.none { it.isActive }) {
                AddPlaylistScreen(viewModel { AddPlaylistViewModel(container) })
            } else {
                Text(stringResource(R.string.app_name), Modifier.align(Alignment.Center))
            }
        }
    }
}
