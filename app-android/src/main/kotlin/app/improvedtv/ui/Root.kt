package app.improvedtv.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.improvedtv.AppContainer
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.feature.live.phone.LivePhoneScreen
import app.improvedtv.feature.playlist.AddPlaylistScreen
import app.improvedtv.feature.playlist.AddPlaylistViewModel
import app.improvedtv.feature.playlist.AddStatus
import app.improvedtv.feature.playlist.PlaylistsScreen
import app.improvedtv.feature.playlist.PlaylistsViewModel
import app.improvedtv.feature.settings.LanguagesScreen
import app.improvedtv.feature.settings.LanguagesViewModel
import app.improvedtv.feature.settings.PlayerSettingsScreen
import app.improvedtv.feature.settings.SettingsScreen
import app.improvedtv.feature.live.tv.LiveTvScreen
import app.improvedtv.player.phone.LivePlayerPhoneScreen
import app.improvedtv.player.tv.LivePlayerTvScreen
import app.improvedtv.ui.theme.ImprovedTvTheme
import app.improvedtv.ui.theme.ImprovedTvTvTheme
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Racine de l'interface : premier lancement tant qu'aucune playlist n'est active, sinon le direct. */
@Composable
fun Root(container: AppContainer, television: Boolean) {
    val theme: @Composable (@Composable () -> Unit) -> Unit = if (television) { c -> ImprovedTvTvTheme(c) } else { c -> ImprovedTvTheme(c) }
    theme {
        Box(Modifier.fillMaxSize().background(NuitBleutee.Background)) {
            val playlists by container.playlistsState.collectAsStateWithLifecycle()
            val loaded = playlists ?: return@Box // lecture en cours : fond seul, sans clignotement
            if (loaded.none { it.isActive }) {
                Box(Modifier.safeDrawingPadding()) { AddPlaylistScreen(viewModel { AddPlaylistViewModel(container) }) }
            } else if (television) {
                TvRoot(container)
            } else {
                PhoneRoot(container)
            }
        }
    }
}

private object Routes {
    const val LIVE = "live"
    const val PLAYER = "player"
    const val PLAYLISTS = "playlists"
    const val ADD_PLAYLIST = "addPlaylist"
    const val SETTINGS = "settings"
    const val LANGUAGES = "languages"
    const val PLAYER_SETTINGS = "playerSettings"
}

/** Réglages, communs au téléphone et à la télé. [padded] : marges des barres système (téléphone). */
private fun NavGraphBuilder.settingsRoutes(nav: NavHostController, container: AppContainer, padded: Boolean) {
    val frame: Modifier = if (padded) Modifier.safeDrawingPadding() else Modifier
    composable(Routes.SETTINGS) {
        Box(frame) {
            SettingsScreen(
                syncState = container.sync.state,
                onPlaylists = { nav.navigate(Routes.PLAYLISTS) },
                onLanguages = { nav.navigate(Routes.LANGUAGES) },
                onPlayer = { nav.navigate(Routes.PLAYER_SETTINGS) },
                onRefreshNow = {
                    container.playlistsState.value?.firstOrNull { it.isActive }?.let { active ->
                        container.appScope.launch { container.sync.refreshAll(active.id) }
                    }
                },
                onBack = { nav.popBackStack() },
            )
        }
    }
    composable(Routes.LANGUAGES) { Box(frame) { LanguagesScreen(viewModel { LanguagesViewModel(container) }, onBack = { nav.popBackStack() }) } }
    composable(Routes.PLAYER_SETTINGS) { Box(frame) { PlayerSettingsScreen(container.playerSettings, onBack = { nav.popBackStack() }) } }
    composable(Routes.PLAYLISTS) {
        Box(frame) { PlaylistsScreen(viewModel { PlaylistsViewModel(container) }, onAdd = { nav.navigate(Routes.ADD_PLAYLIST) }, onBack = { nav.popBackStack() }) }
    }
    composable(Routes.ADD_PLAYLIST) {
        val vm = viewModel { AddPlaylistViewModel(container) }
        val status by vm.status.collectAsStateWithLifecycle()
        LaunchedEffect(status) { if (status == AddStatus.Ready) nav.popBackStack(Routes.LIVE, inclusive = false) }
        Box(frame) { AddPlaylistScreen(vm, onBack = { nav.popBackStack() }) }
    }
}

@Composable
private fun PhoneRoot(container: AppContainer) {
    val nav = rememberNavController()
    val liveVm = viewModel { LiveViewModel(container) }
    var playing by remember { mutableStateOf<ChannelRow?>(null) }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val snackbar = remember { SnackbarHostState() }

    NavHost(
        nav,
        startDestination = Routes.LIVE,
        // Pas de fondu entre écrans : une vidéo (SurfaceView) ne s'estompe pas et resterait visible par-dessus le menu.
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(Routes.LIVE) {
            Box(Modifier.safeDrawingPadding()) {
                LivePhoneScreen(
                    vm = liveVm,
                    syncState = container.sync.state,
                    nowEpochSeconds = container.nowEpochSeconds,
                    onPlay = { row ->
                        scope.launch {
                            val item = liveVm.nowPlaying(row)
                            if (item == null) {
                                snackbar.showSnackbar("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
                            } else {
                                container.player.play(item)
                                playing = row
                                nav.navigate(Routes.PLAYER)
                            }
                        }
                    },
                    onRefresh = {
                        container.playlistsState.value?.firstOrNull { it.isActive }?.let { active ->
                            container.appScope.launch { container.sync.refreshAll(active.id) }
                        }
                    },
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                )
            }
        }
        composable(Routes.PLAYER) {
            val row = playing
            if (row == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                LivePlayerPhoneScreen(container.player, container.playerSettings, liveVm, row, onBack = {
                    container.player.stop()
                    nav.popBackStack()
                })
            }
        }
        settingsRoutes(nav, container, padded = true)
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding()) { SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) }
}

@Composable
private fun TvRoot(container: AppContainer) {
    val nav = rememberNavController()
    val liveVm = viewModel { LiveViewModel(container) }
    var playing by remember { mutableStateOf<ChannelRow?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }

    NavHost(
        nav,
        startDestination = Routes.LIVE,
        // Pas de fondu entre écrans : une vidéo (SurfaceView) ne s'estompe pas et resterait visible par-dessus le menu.
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(Routes.LIVE) {
            LiveTvScreen(
                vm = liveVm,
                player = container.player,
                settings = container.playerSettings,
                previewRow = playing,
                onPreviewRowChange = { row -> playing = row },
                onOpenFullscreen = { row ->
                    playing = row
                    nav.navigate(Routes.PLAYER)
                },
                onOpenSettings = {
                    container.player.stop() // l'aperçu s'arrête en quittant l'écran du direct
                    nav.navigate(Routes.SETTINGS)
                },
                onMessage = { message -> scope.launch { snackbar.showSnackbar(message) } },
            )
        }
        composable(Routes.PLAYER) {
            val row = playing
            if (row == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                LivePlayerTvScreen(
                    container.player, container.playerSettings, liveVm, row, container.nowEpochSeconds,
                    onRowChange = { playing = it }, // la chaîne zappée devient celle de l'aperçu au retour
                    onBack = { nav.popBackStack() },
                )
            }
        }
        settingsRoutes(nav, container, padded = false)
    }
    Box(Modifier.fillMaxSize()) { SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) }
}
