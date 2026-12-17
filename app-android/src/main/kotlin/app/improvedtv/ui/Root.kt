package app.improvedtv.ui

import app.improvedtv.feature.remote.RemoteViewModel
import app.improvedtv.feature.remote.RemoteScreen
import androidx.activity.compose.BackHandler
import app.improvedtv.feature.settings.CategoryList
import app.improvedtv.feature.settings.CategoryListScreen
import app.improvedtv.feature.settings.LanguageListScreen
import app.improvedtv.security.PinScreen
import app.improvedtv.core.playlist.ProtectionLevel
import androidx.compose.runtime.DisposableEffect
import android.view.WindowManager
import app.improvedtv.player.LocalSubtitlePrefs
import androidx.compose.runtime.CompositionLocalProvider
import app.improvedtv.feature.settings.AppearanceScreen
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import android.app.Activity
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
import app.improvedtv.core.catalog.CatalogKind
import androidx.compose.runtime.saveable.rememberSaveable
import app.improvedtv.feature.home.PhoneHome
import app.improvedtv.feature.home.TvHome
import app.improvedtv.feature.home.TvTab
import app.improvedtv.feature.vod.tv.VodTvScreen
import app.improvedtv.player.tv.VodPlayerTvScreen
import app.improvedtv.core.model.Episode
import app.improvedtv.feature.programme.ProgrammeScreen
import app.improvedtv.feature.programme.ProgrammeViewModel
import app.improvedtv.feature.search.SearchScreen
import app.improvedtv.feature.search.SearchViewModel
import app.improvedtv.feature.series.SeriesScreen
import app.improvedtv.feature.series.SeriesViewModel
import app.improvedtv.feature.vod.MovieScreen
import app.improvedtv.feature.vod.MovieViewModel
import app.improvedtv.feature.vod.PosterRow
import app.improvedtv.feature.vod.VodViewModel
import app.improvedtv.player.NextEpisodeOverlay
import app.improvedtv.player.PlayKind
import app.improvedtv.player.NowPlaying
import app.improvedtv.player.phone.VodPlayerPhoneScreen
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
    val mode by container.appearance.mode.collectAsStateWithLifecycle()
    val dark = mode.isDark(isSystemInDarkTheme())
    // Icônes de l'heure et de la barre de gestes : claires sur le thème sombre, foncées sur le clair.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }
    val theme: @Composable (@Composable () -> Unit) -> Unit = if (television) { c -> ImprovedTvTvTheme(dark, c) } else { c -> ImprovedTvTheme(dark, c) }
    val playerPrefs by container.playerSettings.prefs.collectAsStateWithLifecycle()
    theme {
    CompositionLocalProvider(LocalSubtitlePrefs provides playerPrefs.subtitles) {
        Box(Modifier.fillMaxSize().background(NuitBleutee.Background)) {
            val playlists by container.playlistsState.collectAsStateWithLifecycle()
            val load by container.manualLoad.collectAsStateWithLifecycle()
            val showPlaylists by container.showPlaylists.collectAsStateWithLifecycle()
            var addingFromPlaylists by remember { mutableStateOf(false) }
            var remoteFromPlaylists by remember { mutableStateOf(false) }
            val loaded = playlists ?: return@Box // lecture en cours : fond seul, sans clignotement
            val current = load
            // Un chargement manuel commence (ajout validé) : le formulaire est terminé ; après un échec, « Playlists »
            // mène à l'écran Playlists, pas de nouveau au formulaire (relecture finale C2).
            LaunchedEffect(current != null) {
                if (current != null) {
                    addingFromPlaylists = false
                    remoteFromPlaylists = false
                }
            }
            // Contrôle parental (révision du 15/12) : code à chaque accès ; écran sécurisé (pas d'aperçu dans les apps récentes).
            val active = loaded.firstOrNull { it.isActive }
            val unlocked by container.parentalLock.unlockedPlaylists.collectAsStateWithLifecycle()
            val parental = active?.protection == ProtectionLevel.PARENTAL
            SecureWindow(parental)
            if (current != null) {
                StopPlayback(container)
                Box(Modifier.safeDrawingPadding()) {
                    ReloadScreen(current, onRetry = { container.retryManualLoad() }, onPlaylists = container::leaveManualLoadToPlaylists)
                }
            } else if (addingFromPlaylists) {
                Box(Modifier.phoneScreenPadding()) {
                    val vm = viewModel(key = "add-from-playlists") { AddPlaylistViewModel(container) }
                    val status by vm.status.collectAsStateWithLifecycle()
                    LaunchedEffect(status) { if (status == AddStatus.Ready) addingFromPlaylists = false }
                    // Formulaire quitté : vidé (mot de passe compris) ; la prochaine visite repart de zéro.
                    DisposableEffect(vm) { onDispose { vm.reset() } }
                    BackHandler { addingFromPlaylists = false }
                    AddPlaylistScreen(vm, onBack = { addingFromPlaylists = false })
                }
            } else if (remoteFromPlaylists) {
                // « Ajouter à distance » (conception du 16/12) : la playlist s'ajoute depuis un téléphone.
                Box(Modifier.phoneScreenPadding()) {
                    RemoteScreen(
                        viewModel(key = "remote-from-playlists") { RemoteViewModel(container) },
                        firstLaunch = true,
                        onBack = { remoteFromPlaylists = false },
                        onType = { remoteFromPlaylists = false; addingFromPlaylists = true },
                    )
                }
            } else if (showPlaylists || loaded.none { it.isActive }) {
                // Écran Playlists central (révision du 15/12) : premier lancement, échec de chargement, code annulé.
                StopPlayback(container)
                Box(Modifier.phoneScreenPadding()) {
                    val hub = viewModel(key = "playlists-hub") { PlaylistsViewModel(container) }
                    // Retour vers l'accueil seulement si la playlist active est complète (relecture finale I3).
                    val canGoBack by hub.canGoBack.collectAsStateWithLifecycle()
                    PlaylistsScreen(
                        hub,
                        onAdd = { addingFromPlaylists = true },
                        onBack = if (canGoBack) container::closePlaylists else null,
                        onRemote = { remoteFromPlaylists = true },
                    )
                }
            } else if (parental && active != null && active.id !in unlocked) {
                StopPlayback(container)
                Box(Modifier.safeDrawingPadding()) {
                    PinScreen(
                        title = active.name,
                        subtitle = "Entre le code de cette playlist",
                        onSubmit = { pin -> container.protection.check(active.id, pin) },
                        onSuccess = { container.parentalLock.unlock(active.id) },
                        onCancel = container::openPlaylistsScreen,
                    )
                }
            } else if (television) {
                TvRoot(container)
            } else {
                PhoneRoot(container)
            }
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
    const val VOD_PLAYER = "vodPlayer"
    const val SERIES = "series"
    const val SEARCH = "search"
    const val PROGRAMME = "programme"
    const val MOVIE = "movie"
    const val LANGUAGES = "languages"
    const val LANGUAGE_LIST = "languageList"
    const val CATEGORY_LIST = "categoryList"
    const val PLAYER_SETTINGS = "playerSettings"
    const val APPEARANCE = "appearance"
    const val REMOTE = "remote"
}

/** Réglages, communs au téléphone et à la télé. [padded] : marges des barres système (téléphone). */
private fun NavGraphBuilder.settingsRoutes(nav: NavHostController, container: AppContainer, padded: Boolean) {
    // Téléphone : haut sous l'heure, bas libre (les listes défilent sous la barre de gestes) ; télé : rien.
    val frame: @Composable () -> Modifier = { if (padded) Modifier.phoneScreenPadding() else Modifier }
    composable(Routes.SETTINGS) {
        Box(frame()) {
            SettingsScreen(
                syncState = container.sync.state,
                onPlaylists = { nav.navigate(Routes.PLAYLISTS) },
                onLanguages = { nav.navigate(Routes.LANGUAGES) },
                onPlayer = { nav.navigate(Routes.PLAYER_SETTINGS) },
                themeLabel = container.appearance.mode.collectAsStateWithLifecycle().value.label,
                onAppearance = { nav.navigate(Routes.APPEARANCE) },
                onRemote = { nav.navigate(Routes.REMOTE) },
                onRefreshNow = { container.reloadNow() },
                update = updateViewModel(container),
                onBack = { nav.popBackStack() },
            )
        }
    }
    // Langues et ses sous-écrans partagent un modèle (celui de l'entrée « Langues ») ; en le quittant, onLeave.
    composable(Routes.LANGUAGES) { entry ->
        val vm = viewModel(viewModelStoreOwner = entry) { LanguagesViewModel(container) }
        Box(frame()) {
            LanguagesScreen(
                vm,
                onSelectLanguages = { nav.navigate(Routes.LANGUAGE_LIST) },
                onList = { nav.navigate(Routes.CATEGORY_LIST + "/" + it.name) },
                onBack = { vm.onLeave(); nav.popBackStack() },
            )
        }
    }
    composable(Routes.LANGUAGE_LIST) { entry ->
        val parent = remember(entry) { nav.getBackStackEntry(Routes.LANGUAGES) }
        Box(frame()) { LanguageListScreen(viewModel(viewModelStoreOwner = parent) { LanguagesViewModel(container) }, onBack = { nav.popBackStack() }) }
    }
    composable(Routes.CATEGORY_LIST + "/{list}") { entry ->
        val parent = remember(entry) { nav.getBackStackEntry(Routes.LANGUAGES) }
        val list = CategoryList.valueOf(entry.arguments?.getString("list") ?: CategoryList.AUTO_SHOWN.name)
        Box(frame()) { CategoryListScreen(viewModel(viewModelStoreOwner = parent) { LanguagesViewModel(container) }, list, onBack = { nav.popBackStack() }) }
    }
    composable(Routes.REMOTE) {
        Box(frame()) { RemoteScreen(viewModel { RemoteViewModel(container) }, firstLaunch = false, onBack = { nav.popBackStack() }) }
    }
    composable(Routes.APPEARANCE) { Box(frame()) { AppearanceScreen(container.appearance, onBack = { nav.popBackStack() }) } }
    composable(Routes.PLAYER_SETTINGS) { Box(frame()) { PlayerSettingsScreen(container.playerSettings, onBack = { nav.popBackStack() }) } }
    composable(Routes.PLAYLISTS) {
        Box(frame()) {
            PlaylistsScreen(
                viewModel { PlaylistsViewModel(container) },
                onAdd = { nav.navigate(Routes.ADD_PLAYLIST) },
                onBack = { nav.popBackStack() },
                onOpened = { nav.popBackStack(Routes.LIVE, inclusive = false) },
            )
        }
    }
    composable(Routes.ADD_PLAYLIST) {
        val vm = viewModel { AddPlaylistViewModel(container) }
        val status by vm.status.collectAsStateWithLifecycle()
        LaunchedEffect(status) { if (status == AddStatus.Ready) nav.popBackStack(Routes.LIVE, inclusive = false) }
        Box(frame()) { AddPlaylistScreen(vm, onBack = { nav.popBackStack() }) }
    }
}

@Composable
private fun PhoneRoot(container: AppContainer) {
    val nav = rememberNavController()
    val liveVm = viewModel { LiveViewModel(container) }
    val moviesVm = viewModel(key = "vod-MOVIE") { VodViewModel(container, CatalogKind.MOVIE) }
    val seriesVm = viewModel(key = "vod-SERIES") { VodViewModel(container, CatalogKind.SERIES) }
    var playing by remember { mutableStateOf<ChannelRow?>(null) }
    var vodPlaying by remember { mutableStateOf<NowPlaying?>(null) }
    var openSeries by remember { mutableStateOf<PosterRow?>(null) }
    var openMovie by remember { mutableStateOf<PosterRow?>(null) }
    var playingSeries by remember { mutableStateOf<SeriesViewModel?>(null) }
    var programmeOf by remember { mutableStateOf<ChannelRow?>(null) }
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
            Box(Modifier.phoneScreenPadding()) {
                PhoneHome(
                    live = liveVm,
                    movies = moviesVm,
                    series = seriesVm,
                    syncState = container.sync.state,
                    nowEpochSeconds = container.nowEpochSeconds,
                    onPlayChannel = { row ->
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
                    onOpenMovie = { row ->
                        openMovie = row
                        nav.navigate(Routes.MOVIE)
                    },
                    onOpenSeries = { row ->
                        openSeries = row
                        nav.navigate(Routes.SERIES)
                    },
                    onSearch = { nav.navigate(Routes.SEARCH) },
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                )
            }
        }
        composable(Routes.SEARCH) {
            val searchVm = viewModel { SearchViewModel(container) }
            Box(Modifier.phoneScreenPadding()) {
                SearchScreen(
                    vm = searchVm,
                    onOpenChannel = { found ->
                        scope.launch {
                            val row = liveVm.openFromSearch(found.hit) ?: return@launch
                            val item = liveVm.nowPlaying(row) ?: return@launch snackbar.showSnackbar("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.").let {}
                            container.player.play(item)
                            playing = row
                            nav.navigate(Routes.PLAYER)
                        }
                    },
                    onOpenMovie = { row ->
                        openMovie = row
                        nav.navigate(Routes.MOVIE)
                    },
                    onOpenSeries = { row ->
                        openSeries = row
                        nav.navigate(Routes.SERIES)
                    },
                    onBack = { nav.popBackStack() },
                )
            }
        }
        composable(Routes.SERIES) {
            val row = openSeries
            if (row == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                val vm = viewModel(key = "series-${row.item.id}") { SeriesViewModel(container, row.item) }
                Box(Modifier.phoneScreenPadding()) {
                    SeriesScreen(
                        vm = vm,
                        row = row,
                        television = false,
                        onPlay = { item ->
                            container.player.play(item)
                            vodPlaying = item
                            playingSeries = vm
                            nav.navigate(Routes.VOD_PLAYER)
                        },
                        onBack = { nav.popBackStack() },
                        onMessage = { message -> scope.launch { snackbar.showSnackbar(message) } },
                    )
                }
            }
        }
        composable(Routes.MOVIE) {
            val row = openMovie
            if (row == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                val vm = viewModel(key = "movie-${row.item.id}") { MovieViewModel(container, row) }
                Box(Modifier.phoneScreenPadding()) {
                    MovieScreen(
                        vm = vm,
                        television = false,
                        onPlay = { item ->
                            container.player.play(item)
                            vodPlaying = item
                            nav.navigate(Routes.VOD_PLAYER)
                        },
                        onBack = { nav.popBackStack() },
                        onMessage = { message -> scope.launch { snackbar.showSnackbar(message) } },
                    )
                }
            }
        }
        composable(Routes.VOD_PLAYER) {
            VodPlayerRoute(container, vodPlaying, playingSeries, television = false, onPlaying = { vodPlaying = it }, onLeave = { nav.popBackStack() })
        }
        composable(Routes.PLAYER) {
            val row = playing
            if (row == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                LivePlayerPhoneScreen(
                    container.player, container.playerSettings, liveVm, row,
                    onBack = {
                        container.player.stop()
                        nav.popBackStack()
                    },
                    onRowChange = { playing = it },
                    onOpenProgramme = { channel ->
                        programmeOf = channel
                        nav.navigate(Routes.PROGRAMME)
                    },
                )
            }
        }
        composable(Routes.PROGRAMME) {
            val channel = programmeOf
            if (channel == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                val vm = viewModel(key = "programme-${channel.item.id}") { ProgrammeViewModel(container, channel) }
                Box(Modifier.phoneScreenPadding()) { ProgrammeScreen(vm, channel, container.nowEpochSeconds, onBack = { nav.popBackStack() }) }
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
    val moviesVm = viewModel(key = "vod-MOVIE") { VodViewModel(container, CatalogKind.MOVIE) }
    val seriesVm = viewModel(key = "vod-SERIES") { VodViewModel(container, CatalogKind.SERIES) }
    var playing by remember { mutableStateOf<ChannelRow?>(null) }
    var vodPlaying by remember { mutableStateOf<NowPlaying?>(null) }
    var openSeries by remember { mutableStateOf<PosterRow?>(null) }
    var openMovie by remember { mutableStateOf<PosterRow?>(null) }
    var playingSeries by remember { mutableStateOf<SeriesViewModel?>(null) }
    var programmeOf by remember { mutableStateOf<ChannelRow?>(null) }
    var tab by rememberSaveable { mutableStateOf(TvTab.LIVE) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val message: (String) -> Unit = { text -> scope.launch { snackbar.showSnackbar(text) } }
    val playVod: (NowPlaying) -> Unit = { item ->
        container.player.play(item)
        vodPlaying = item
        nav.navigate(Routes.VOD_PLAYER)
    }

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
            TvHome(
                tab = tab,
                onTab = { next ->
                    if (tab == TvTab.LIVE && next != TvTab.LIVE) container.player.stop() // l'aperçu s'arrête en quittant le direct
                    tab = next
                },
                onSearch = {
                    container.player.stop() // l'aperçu du direct s'arrête en quittant l'écran
                    nav.navigate(Routes.SEARCH)
                },
                onOpenSettings = {
                    container.player.stop()
                    nav.navigate(Routes.SETTINGS)
                },
            ) { current ->
                when (current) {
                    TvTab.LIVE -> LiveTvScreen(
                        vm = liveVm,
                        player = container.player,
                        settings = container.playerSettings,
                        previewRow = playing,
                        onPreviewRowChange = { row -> playing = row },
                        onOpenFullscreen = { row ->
                            playing = row
                            nav.navigate(Routes.PLAYER)
                        },
                        onOpenProgramme = { row ->
                            programmeOf = row
                            nav.navigate(Routes.PROGRAMME)
                        },
                        onMessage = message,
                    )
                    TvTab.MOVIES -> VodTvScreen(moviesVm, onOpenMovie = { row ->
                        openMovie = row
                        nav.navigate(Routes.MOVIE)
                    }, onOpenSeries = {}, onBack = { tab = TvTab.LIVE })
                    TvTab.SERIES -> VodTvScreen(seriesVm, onOpenMovie = {}, onOpenSeries = { row ->
                        openSeries = row
                        nav.navigate(Routes.SERIES)
                    }, onBack = { tab = TvTab.LIVE })
                }
            }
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
                    onOpenProgramme = { row ->
                        programmeOf = row
                        nav.navigate(Routes.PROGRAMME)
                    },
                )
            }
        }
        composable(Routes.PROGRAMME) {
            val channel = programmeOf
            if (channel == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                val vm = viewModel(key = "programme-${channel.item.id}") { ProgrammeViewModel(container, channel) }
                ProgrammeScreen(vm, channel, container.nowEpochSeconds, onBack = { nav.popBackStack() })
            }
        }
        composable(Routes.SEARCH) {
            val searchVm = viewModel { SearchViewModel(container) }
            SearchScreen(
                vm = searchVm,
                onOpenChannel = { found ->
                    scope.launch {
                        val row = liveVm.openFromSearch(found.hit) ?: return@launch
                        val item = liveVm.nowPlaying(row) ?: return@launch message("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
                        container.player.play(item)
                        playing = row
                        tab = TvTab.LIVE
                        // Retour du plein écran : les trois colonnes avec l'aperçu en cours (spec §2), pas la recherche.
                        nav.navigate(Routes.PLAYER) { popUpTo(Routes.LIVE) }
                    }
                },
                onOpenMovie = { row ->
                    openMovie = row
                    nav.navigate(Routes.MOVIE)
                },
                onOpenSeries = { row ->
                    openSeries = row
                    nav.navigate(Routes.SERIES)
                },
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SERIES) {
            val row = openSeries
            if (row == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                val vm = viewModel(key = "series-${row.item.id}") { SeriesViewModel(container, row.item) }
                SeriesScreen(vm, row, television = true, onPlay = { item ->
                    playingSeries = vm
                    playVod(item)
                }, onBack = { nav.popBackStack() }, onMessage = message)
            }
        }
        composable(Routes.MOVIE) {
            val row = openMovie
            if (row == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                val vm = viewModel(key = "movie-${row.item.id}") { MovieViewModel(container, row) }
                MovieScreen(vm, television = true, onPlay = playVod, onBack = { nav.popBackStack() }, onMessage = message)
            }
        }
        composable(Routes.VOD_PLAYER) {
            VodPlayerRoute(container, vodPlaying, playingSeries, television = true, onPlaying = { vodPlaying = it }, onLeave = { nav.popBackStack() })
        }
        settingsRoutes(nav, container, padded = false)
    }
    Box(Modifier.fillMaxSize()) { SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) }
}

/**
 * Plein écran d'un film ou d'un épisode (téléphone ou télé). À la fin d'un épisode, l'épisode suivant est proposé avec
 * un compte à rebours annulable (si la série a été ouverte) ; sinon, retour à la liste.
 */
@Composable
private fun VodPlayerRoute(
    container: AppContainer,
    item: NowPlaying?,
    series: SeriesViewModel?,
    television: Boolean,
    onPlaying: (NowPlaying) -> Unit,
    onLeave: () -> Unit,
) {
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var nextUp by remember { mutableStateOf<Episode?>(null) }
    if (item == null) {
        LaunchedEffect(Unit) { onLeave() }
        return
    }
    val leave = {
        container.player.stop()
        onLeave()
    }
    val onEnded: (NowPlaying) -> Unit = { ended ->
        val next = if (ended.kind == PlayKind.EPISODE) series?.nextAfter(ended.itemId) else null
        if (next != null) nextUp = next else leave()
    }
    if (television) {
        VodPlayerTvScreen(container.player, container.playerSettings, item, onBack = { leave() }, onEnded = onEnded)
    } else {
        VodPlayerPhoneScreen(container.player, container.playerSettings, item, onBack = { leave() }, onEnded = onEnded)
    }
    nextUp?.let { next ->
        NextEpisodeOverlay(
            label = "S${next.season} E${next.number} · ${next.title}",
            onPlayNow = {
                nextUp = null
                scope.launch {
                    series?.nowPlaying(next, fromStart = true)?.let { following ->
                        container.player.play(following)
                        onPlaying(following)
                    }
                }
            },
            onCancel = {
                nextUp = null
                leave()
            },
        )
    }
}

/** Écran « sécurisé » pendant qu'une playlist sous contrôle parental est ouverte : ni capture, ni aperçu dans les récentes. */
@Composable
private fun SecureWindow(secure: Boolean) {
    val view = LocalView.current
    DisposableEffect(secure) {
        val window = (view.context as? Activity)?.window
        if (secure) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (secure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/**
 * Écran qui remplace l'app (code parental, chargement, écran Playlists central) : plus aucune chaîne ne joue derrière
 * (relecture finale C1).
 */
@Composable
private fun StopPlayback(container: AppContainer) {
    LaunchedEffect(Unit) { container.stopPlayback() }
}

/** Mises à jour : modèle lié à l'activité (le téléchargement continue si on quitte les réglages). */
@androidx.compose.runtime.Composable
private fun updateViewModel(container: app.improvedtv.AppContainer): app.improvedtv.feature.update.UpdateViewModel {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val owner = androidx.activity.compose.LocalActivity.current as androidx.lifecycle.ViewModelStoreOwner
    return androidx.lifecycle.viewmodel.compose.viewModel(viewModelStoreOwner = owner, key = "updates") {
        app.improvedtv.feature.update.UpdateViewModel(
            checker = container.updates,
            installer = app.improvedtv.feature.update.SystemApkInstaller(context),
            currentVersion = app.improvedtv.feature.update.installedVersion(context),
            downloadDir = java.io.File(context.cacheDir, "updates"),
            debugBuild = app.improvedtv.feature.update.isDebugBuild(context),
        )
    }
}
