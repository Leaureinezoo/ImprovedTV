package app.improvedtv.player.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.player.PlayerController
import app.improvedtv.player.PlayerSettings
import app.improvedtv.player.VideoSurface
import app.improvedtv.player.ViewMode

/** Plein écran du direct sur télé : même flux que l'aperçu ; retour = les trois colonnes, aperçu en cours. */
@Composable
fun LivePlayerTvScreen(player: PlayerController, settings: PlayerSettings, vm: LiveViewModel, start: ChannelRow, onBack: () -> Unit) {
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize()) {
        VideoSurface(player, ViewMode.FULLSCREEN, prefs.aspect, Modifier.fillMaxSize())
    }
}
