package app.improvedtv

import app.improvedtv.core.player.PlayerSettings
import app.improvedtv.core.security.PlaylistProtection
import app.improvedtv.core.security.ParentalLock
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.sync.SyncState
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.sync.StepStatus
import app.improvedtv.core.sync.StepProgress
import app.improvedtv.ui.theme.SharedPrefsAppearanceStore
import app.improvedtv.ui.theme.InMemoryAppearanceStore
import app.improvedtv.ui.theme.AppearanceStore
import app.improvedtv.ui.theme.AppearanceSettings
import app.improvedtv.core.model.TitleDetails
import android.content.Context
import app.improvedtv.core.catalog.CatalogSearch
import app.improvedtv.core.epg.ProgrammeRow
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.CategoryFilter
import app.improvedtv.core.db.DriverFactory
import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.db.createDatabase
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.EpgSync
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.playlist.Maintenance
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.playlist.SavedPlaylist
import app.improvedtv.core.secret.AndroidKeystoreSecretStore
import app.improvedtv.core.secret.SecretStore
import app.improvedtv.core.sync.SyncCoordinator
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.model.SeriesInfo
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.XtreamException
import app.improvedtv.core.xtream.createHttpClient
import app.improvedtv.player.ExoPlayerEngine
import app.improvedtv.player.NowPlaying
import app.improvedtv.player.PlayKind
import app.improvedtv.player.ProgressSaver
import app.improvedtv.player.PlaybackEngine
import app.improvedtv.player.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import app.improvedtv.core.session.ManualLoad
import app.improvedtv.core.session.PlaylistSession
import app.improvedtv.core.remote.RemoteApi
import app.improvedtv.core.remote.RemoteConfig
import app.improvedtv.core.remote.RemoteSync
import app.improvedtv.core.remote.SecretIdentityStore
import kotlin.time.Clock

/**
 * Injection de dépendances manuelle (spec 1c) : une instance par processus, créée par [ImprovedTvApp].
 * Constructible sans Android (base JDBC, secrets en mémoire) pour les tests des ViewModels.
 */
class AppContainer(
    val db: ImprovedTVDatabase,
    private val secrets: SecretStore,
    val cacheDir: Path,
    clientFor: ((XtreamCredentials) -> XtreamClient)? = null,
    val nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds },
    /** Horloge monotone (ms) : elle ne recule jamais, même si l'heure du système change. */
    elapsedMillis: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val engineFactory: () -> PlaybackEngine = { error("Aucun lecteur vidéo dans ce conteneur") },
    appearanceStore: AppearanceStore = InMemoryAppearanceStore(),
    /** Service de gestion à distance (remote/worker) ; vide : pas de gestion à distance (tests). */
    remoteBaseUrl: String = RemoteConfig.DEFAULT_BASE_URL,
) {
    /** Thème choisi dans Réglages > Apparence (lu tout de suite : le premier écran a déjà le bon thème). */
    val appearance = AppearanceSettings(appearanceStore)

    private val http by lazy { createHttpClient() }

    /** Mises à jour de l'app publiées sur GitHub (Réglages > Mises à jour). */
    val updates by lazy { app.improvedtv.core.update.UpdateChecker(http) }
    val clientFor: (XtreamCredentials) -> XtreamClient = clientFor ?: { XtreamClient(it, http) }

    val playlistRepo = PlaylistRepository(db, nowEpochSeconds)
    val catalogStore = CatalogStore(db)
    val epgStore = EpgStore(db)
    val languages = LanguageSettings(db)
    val catalogSearch = CatalogSearch(db, languages)
    val filter = CategoryFilter(catalogStore, languages)
    val userData = UserDataStore(db, nowEpochSeconds)
    val playlists = PlaylistService(playlistRepo, secrets, catalogStore, userData, epgStore)

    /** Protection des playlists par un code (révision du 15/12). */
    val protection = PlaylistProtection(playlistRepo, secrets, nowEpochSeconds)

    /** Contrôle parental : playlists déverrouillées pendant cette session. */
    val parentalLock = ParentalLock(elapsedMillis)

    /**
     * Retour au premier plan. Contrôle parental reverrouillé : la chaîne en cours ne reprend pas (sinon son son
     * passerait derrière l'écran du code, relecture finale C1).
     */
    fun onAppForeground() {
        parentalLock.onAppForeground()
        if (activeParentalLocked()) player.stop()
        player.onAppForeground()
    }

    /**
     * Passage en arrière-plan ; [finishing] : l'utilisateur quitte l'app (retour). Dans ce cas, tout est reverrouillé
     * aussitôt (Android 8 à 11 relancent l'app sans passer par l'arrière-plan, relecture finale M13).
     */
    fun onAppBackground(finishing: Boolean) {
        if (finishing) {
            player.stop()
            parentalLock.lockAll()
        }
        player.onAppBackground()
        parentalLock.onAppBackground()
    }

    private fun activeParentalLocked(): Boolean {
        val active = playlistsState.value?.firstOrNull { it.isActive } ?: return false
        return active.protection == ProtectionLevel.PARENTAL && !parentalLock.isUnlocked(active.id)
    }
    val sync = SyncCoordinator(
        playlists,
        CatalogSync(catalogStore, languages, nowEpochSeconds),
        EpgSync(db, epgStore, languages, cacheDir, nowEpochSeconds),
        catalogStore,
        epgStore,
        this.clientFor,
        nowEpochSeconds,
    )

    /** Travaux qui survivent aux écrans (rechargements, ménage) : jamais sur le fil principal. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val playerSettings = PlayerSettings(db, appScope)

    /** Lecteur unique (aperçu et plein écran) ; utilisé depuis le fil principal. */
    private val playerHolder = lazy {
        val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        PlayerController(mainScope, engineFactory).also { ProgressSaver(mainScope, it, ::saveProgress) }
    }
    val player: PlayerController by playerHolder

    /** Arrête la lecture s'il y en a une (sans créer de lecteur). */
    fun stopPlayback() {
        if (playerHolder.isInitialized()) player.stop()
    }

    private val _resumeVersion = MutableStateFlow(0L)

    /** Change à chaque reprise enregistrée : « Reprendre » et les marques des épisodes se relisent. */
    val resumeVersion: StateFlow<Long> = _resumeVersion.asStateFlow()

    fun notifyResumeChanged() = _resumeVersion.update { it + 1 }

    /**
     * Écrit la reprise d'un film ou d'un épisode, hors du fil principal, pour la playlist active. Seule une sauvegarde
     * [final] (pause, arrêt, arrière-plan, fin) fait relire « Reprendre » et les marques des épisodes.
     */
    internal fun saveProgress(item: NowPlaying, positionMs: Long, durationMs: Long, final: Boolean) {
        appScope.launch {
            val playlistId = playlistsState.value?.firstOrNull { it.isActive }?.id ?: playlistRepo.active()?.id ?: return@launch
            when (item.kind) {
                PlayKind.MOVIE -> userData.saveMovieProgress(playlistId, item.itemId, positionMs, durationMs)
                PlayKind.EPISODE -> item.episode?.let { userData.saveEpisodeProgress(playlistId, item.itemId, it, positionMs, durationMs) }
                PlayKind.LIVE -> return@launch
            }
            if (final) notifyResumeChanged()
        }
    }

    /** Session des playlists (cœur commun, partagée avec l'Apple TV) : chargements manuels, ouverture, suppression. */
    val session = PlaylistSession(
        db, cacheDir, sync, playlistRepo, playlists, catalogStore, epgStore, languages, filter, appScope,
        onCatalogChanged = { notifyCatalogChanged() },
    )

    fun credentials(playlistId: Long): XtreamCredentials? = session.credentials(playlistId)

    fun forgetCredentials(playlistId: Long) = session.forgetCredentials(playlistId)

    val deleting: StateFlow<Set<Long>> get() = session.deleting

    fun deletePlaylist(playlist: SavedPlaylist): Job = session.deletePlaylist(playlist)

    val manualLoad: StateFlow<ManualLoad?> get() = session.manualLoad

    val showPlaylists: StateFlow<Boolean> get() = session.showPlaylists

    fun closePlaylists() = session.closePlaylists()

    fun openPlaylistsScreen() = session.openPlaylistsScreen()

    fun startManualLoad(playlistId: Long, steps: Set<SyncStep> = SyncStep.entries.toSet(), activate: Boolean = false): Job? =
        session.startManualLoad(playlistId, steps, activate)

    fun retryManualLoad(): Job? = session.retryManualLoad()

    fun leaveManualLoadToPlaylists() = session.leaveManualLoadToPlaylists()

    fun reloadNow(): Job? = session.reloadNow()

    /** Par (playlist, série) : deux fournisseurs peuvent avoir les mêmes numéros. */
    private val seriesCache = TimedCache<Pair<Long, Long>, SeriesInfo>(SERIES_CACHE_SIZE, DETAILS_CACHE_SECONDS)
    private val vodDetailsCache = TimedCache<Pair<Long, Long>, TitleDetails>(VOD_DETAILS_CACHE_SIZE, DETAILS_CACHE_SECONDS)

    /**
     * Saisons et épisodes d'une série (appel réseau, hors du fil principal), gardés 30 min en mémoire pour 20 séries :
     * revenir sur une série ne la recharge pas. Lève XtreamException (message sans identifiants) en cas d'échec.
     */
    suspend fun seriesInfo(playlistId: Long, seriesId: Long): SeriesInfo = withContext(Dispatchers.IO) {
        val now = nowEpochSeconds()
        seriesCache.get(playlistId to seriesId, now)?.let { return@withContext it }
        val credentials = credentials(playlistId) ?: throw XtreamException("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
        val info = clientFor(credentials).seriesInfo(seriesId)
        seriesCache.put(playlistId to seriesId, now, info)
        info
    }

    /** Fiche d'un film chez le fournisseur (`get_vod_info`), gardée 30 min pour 50 films. Lève XtreamException. */
    suspend fun vodDetails(playlistId: Long, vodId: Long): TitleDetails = withContext(Dispatchers.IO) {
        val now = nowEpochSeconds()
        vodDetailsCache.get(playlistId to vodId, now)?.let { return@withContext it }
        val credentials = credentials(playlistId) ?: throw XtreamException("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
        val details = clientFor(credentials).vodInfo(vodId)
        vodDetailsCache.put(playlistId to vodId, now, details)
        details
    }

    private val _favoritesVersion = MutableStateFlow(0L)

    /** Change quand un film ou une série est ajouté aux favoris ou retiré : la catégorie « Favoris » se relit. */
    val favoritesVersion: StateFlow<Long> = _favoritesVersion.asStateFlow()

    fun notifyFavoritesChanged() = _favoritesVersion.update { it + 1 }

    /** Guide court du fournisseur (`get_short_epg`) d'une chaîne : à défaut de guide XMLTV pour elle. */
    suspend fun shortEpg(playlistId: Long, streamId: Long, limit: Int): List<ProgrammeRow> = withContext(Dispatchers.IO) {
        val credentials = credentials(playlistId) ?: throw XtreamException("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
        clientFor(credentials).shortEpg(streamId, limit)
    }

    private val _catalogVersion = MutableStateFlow(0L)

    /** Change quand l'utilisateur montre ou cache des catégories, ou change de langues : les listes se relisent. */
    val catalogVersion: StateFlow<Long> = _catalogVersion.asStateFlow()

    fun notifyCatalogChanged() = _catalogVersion.update { it + 1 }

    val playlistsState: StateFlow<List<SavedPlaylist>?> get() = session.playlistsState

    suspend fun reloadPlaylists() = session.reloadPlaylists()

    /** Gestion à distance : identité de l'appareil, synchronisation au lancement puis toutes les 10 minutes. */
    val remote = RemoteSync(
        api = remoteBaseUrl.takeIf { it.startsWith("https://") }?.let { RemoteApi(it, http) },
        identityStore = SecretIdentityStore(secrets),
        secrets = secrets,
        db = db,
        session = session,
        playlists = playlists,
        playlistRepo = playlistRepo,
        nowEpochSeconds = nowEpochSeconds,
    )
    val remoteBaseUrl: String = remoteBaseUrl.trimEnd('/')

    fun startup(): Job {
        remote.start(appScope)
        return session.startup()
    }

    fun missingSteps(playlistId: Long): Set<SyncStep> = session.missingSteps(playlistId)

    fun openPlaylist(playlistId: Long): Job = session.openPlaylist(playlistId)

    companion object {
        private const val SERIES_CACHE_SIZE = 20
        private const val VOD_DETAILS_CACHE_SIZE = 50
        private const val DETAILS_CACHE_SECONDS = 30 * 60L

        fun create(context: Context): AppContainer = AppContainer(
            db = createDatabase(DriverFactory(context)),
            secrets = AndroidKeystoreSecretStore(context),
            cacheDir = Path(context.cacheDir.path),
            engineFactory = { ExoPlayerEngine(context.applicationContext) },
            appearanceStore = SharedPrefsAppearanceStore(context.applicationContext),
        )
    }
}

/** Petit cache en mémoire : les [maxSize] entrées les plus récemment lues, chacune valable [ttlSeconds]. */
private class TimedCache<K, V>(private val maxSize: Int, private val ttlSeconds: Long) {
    private val map = object : LinkedHashMap<K, Pair<Long, V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Pair<Long, V>>?) = size > maxSize
    }

    fun get(key: K, now: Long): V? = synchronized(map) { map[key]?.takeIf { now - it.first < ttlSeconds }?.second }

    fun put(key: K, now: Long, value: V) {
        synchronized(map) { map[key] = now to value }
    }
}
