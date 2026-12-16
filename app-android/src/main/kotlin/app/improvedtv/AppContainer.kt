package app.improvedtv

import app.improvedtv.core.player.PlayerSettings
import app.improvedtv.security.PlaylistProtection
import app.improvedtv.security.ParentalLock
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
import kotlin.time.Clock

/**
 * Injection de dépendances manuelle (spec 1c) : une instance par processus, créée par [ImprovedTvApp].
 * Constructible sans Android (base JDBC, secrets en mémoire) pour les tests des ViewModels.
 */
class AppContainer(
    val db: ImprovedTVDatabase,
    secrets: SecretStore,
    val cacheDir: Path,
    clientFor: ((XtreamCredentials) -> XtreamClient)? = null,
    val nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds },
    /** Horloge monotone (ms) : elle ne recule jamais, même si l'heure du système change. */
    elapsedMillis: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val engineFactory: () -> PlaybackEngine = { error("Aucun lecteur vidéo dans ce conteneur") },
    appearanceStore: AppearanceStore = InMemoryAppearanceStore(),
) {
    /** Thème choisi dans Réglages > Apparence (lu tout de suite : le premier écran a déjà le bon thème). */
    val appearance = AppearanceSettings(appearanceStore)

    private val http by lazy { createHttpClient() }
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

    private val credentialsCache = java.util.concurrent.ConcurrentHashMap<Long, XtreamCredentials>()

    /**
     * Identifiants d'une playlist, gardés en mémoire après le premier déchiffrement (Keystore coûteux à chaque aperçu
     * ou zap). À appeler hors du fil principal. Null si le mot de passe a disparu.
     */
    fun credentials(playlistId: Long): XtreamCredentials? =
        credentialsCache[playlistId] ?: playlists.credentials(playlistId)?.also { credentialsCache[playlistId] = it }

    /** Après un changement de mot de passe ou une suppression. */
    fun forgetCredentials(playlistId: Long) {
        credentialsCache.remove(playlistId)
    }

    private val _deleting = MutableStateFlow<Set<Long>>(emptySet())

    /** Playlists dont la suppression est en cours (elle attend la fin d'un rechargement) : affichées « Suppression… ». */
    val deleting: StateFlow<Set<Long>> = _deleting.asStateFlow()

    /**
     * Suppression confirmée, menée par l'app (elle aboutit même si l'écran est quitté). Si c'était la playlist active,
     * une autre devient active, pour ne pas renvoyer l'utilisateur au premier lancement.
     */
    fun deletePlaylist(playlist: SavedPlaylist): Job = appScope.launch {
        _deleting.update { it + playlist.id }
        try {
            sync.deletePlaylist(playlist.id)
            forgetCredentials(playlist.id)
            // Seulement une playlist complète : jamais d'accueil à moitié vide (relecture finale I3).
            val next = if (playlist.isActive) playlistRepo.all().firstOrNull { sync.isComplete(it.id) } else null
            next?.let { playlistRepo.setActive(it.id) }
            reloadPlaylists()
            next?.let { sync.refreshIfNeeded(it.id) }
        } finally {
            _deleting.update { it - playlist.id }
        }
    }

    private val _manualLoad = MutableStateFlow<ManualLoad?>(null)
    /** Vrai pendant un chargement manuel ; repasse à faux juste avant que son résultat (fin ou échec) s'affiche. */
    private val manualRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Non nul : un chargement lancé à la main couvre l'app jusqu'au bout (révision du 15/12). */
    val manualLoad: StateFlow<ManualLoad?> = _manualLoad.asStateFlow()

    private val _showPlaylists = MutableStateFlow(false)

    /** Vrai : l'écran Playlists est demandé (après un échec de chargement, ou un code annulé). */
    val showPlaylists: StateFlow<Boolean> = _showPlaylists.asStateFlow()

    fun closePlaylists() {
        _showPlaylists.value = false
    }

    /** Écran Playlists demandé (code annulé, par exemple). */
    fun openPlaylistsScreen() {
        _showPlaylists.value = true
    }

    /**
     * Chargement manuel des étapes [steps] de la playlist : rien d'autre n'est accessible pendant ce temps. Reste
     * affiché en cas d'échec. Null si un chargement manuel est déjà en cours.
     */
    fun startManualLoad(playlistId: Long, steps: Set<SyncStep> = SyncStep.entries.toSet(), activate: Boolean = false): Job? {
        if (!manualRunning.compareAndSet(false, true)) return null
        val previous = _manualLoad.value?.takeIf { it.playlistId == playlistId }
        val title = playlistsState.value?.firstOrNull { it.id == playlistId }?.name
            ?: previous?.title
            ?: playlistRepo.all().firstOrNull { it.id == playlistId }?.name.orEmpty()
        val merged = previous?.progress.orEmpty() + steps.associateWith { StepProgress(StepStatus.PENDING) }
        _manualLoad.value = ManualLoad(
            playlistId, title, SyncStep.entries.filter { it in merged }.associateWith { merged.getValue(it) },
            activate = activate || previous?.activate == true,
        )
        return appScope.launch {
            val observer = launch { sync.state.collect { state -> mergeProgress(steps, state) } }
            try {
                sync.refresh(playlistId, steps)
            } catch (e: Throwable) {
                manualRunning.set(false)
                throw e
            } finally {
                observer.cancel()
            }
            mergeProgress(steps, sync.state.value)
            val load = _manualLoad.value
            val failed = load?.progress?.filterKeys { it in steps }?.values?.filter { it.status == StepStatus.FAILED }.orEmpty()
            if (failed.isEmpty() && load?.activate == true) withContext(Dispatchers.IO) { playlistRepo.setActive(playlistId) }
            reloadPlaylists()
            // Publié en dernier : « Réessayer » est possible dès que l'échec s'affiche.
            manualRunning.set(false)
            if (failed.isEmpty()) {
                if (load?.activate == true) closePlaylists()
                _manualLoad.value = null
            } else {
                _manualLoad.update { it?.copy(failure = failed.mapNotNull { f -> f.reason }.distinct().joinToString(" ; ")) }
            }
        }
    }

    /** Les états d'un rechargement automatique en cours (autres étapes) ne se mêlent pas à ceux du chargement manuel. */
    private fun mergeProgress(steps: Set<SyncStep>, state: SyncState) {
        val incoming = when (state) {
            is SyncState.Running -> state.steps
            is SyncState.Failed -> state.steps
            SyncState.Idle -> return
        }
        if (incoming.keys != steps) return
        _manualLoad.update { load -> load?.copy(progress = load.progress + incoming) }
    }

    /** « Réessayer » : seulement les étapes en échec ; les autres restent acquises. */
    fun retryManualLoad(): Job? {
        val load = _manualLoad.value ?: return null
        val failed = load.failedSteps.takeIf { it.isNotEmpty() } ?: return null
        return startManualLoad(load.playlistId, failed, load.activate)
    }

    /** « Playlists » depuis un chargement en échec. */
    fun leaveManualLoadToPlaylists() {
        _manualLoad.value = null
        _showPlaylists.value = true
    }

    /** Réglages > « Recharger maintenant » : chargement manuel de toute la playlist active. */
    fun reloadNow(): Job? = playlistsState.value?.firstOrNull { it.isActive }?.let { startManualLoad(it.id) }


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

    private val _playlistsState = MutableStateFlow<List<SavedPlaylist>?>(null)

    /** Playlists enregistrées ; null tant qu'elles ne sont pas encore lues. */
    val playlistsState: StateFlow<List<SavedPlaylist>?> = _playlistsState.asStateFlow()

    suspend fun reloadPlaylists() = withContext(Dispatchers.IO) { _playlistsState.value = playlistRepo.all() }

    /** Au lancement : ménage (données orphelines, guides temporaires), puis rechargement des parties périmées. */
    fun startup(): Job = appScope.launch {
        try {
            Maintenance.cleanOrphans(db, cacheDir)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Ménage non bloquant : il sera retenté au prochain lancement.
        }
        // Règles de langue changées avec l'app (États-Unis à part, 15/12) : langue des catégories enregistrées recalculée.
        withContext(Dispatchers.IO) {
            if (languages.consumeReclassifyPending()) {
                playlistRepo.all().forEach { filter.reclassify(it.id) }
                notifyCatalogChanged()
            }
        }
        reloadPlaylists()
        val active = playlistRepo.active() ?: return@launch
        // Playlist jamais chargée en entier (échec, app tuée en plein chargement) : chargement bloquant (révision du 15/12).
        if (withContext(Dispatchers.IO) { sync.isComplete(active.id) }) {
            sync.refreshIfNeeded(active.id)
        } else {
            startManualLoad(active.id, withContext(Dispatchers.IO) { missingSteps(active.id) })?.join()
        }
    }

    /** Étapes dont la playlist n'a encore aucune donnée (toutes si elle n'a jamais été chargée). */
    fun missingSteps(playlistId: Long): Set<SyncStep> = buildSet {
        if (catalogStore.state(playlistId, CatalogKind.LIVE) == null) add(SyncStep.LIVE)
        if (epgStore.state(playlistId) == null) add(SyncStep.GUIDE)
        if (catalogStore.state(playlistId, CatalogKind.MOVIE) == null) add(SyncStep.MOVIES)
        if (catalogStore.state(playlistId, CatalogKind.SERIES) == null) add(SyncStep.SERIES)
    }.ifEmpty { SyncStep.entries.toSet() }

    /**
     * « Ouvrir » depuis l'écran Playlists : complète → active tout de suite (parties périmées rechargées en
     * arrière-plan) ; incomplète → chargement bloquant de ce qui manque, puis active.
     */
    fun openPlaylist(playlistId: Long): Job = appScope.launch {
        val complete = withContext(Dispatchers.IO) { sync.isComplete(playlistId) }
        if (!complete) {
            // Active seulement une fois tout chargé ; en échec, la playlist précédente reste active (relecture finale I3).
            startManualLoad(playlistId, withContext(Dispatchers.IO) { missingSteps(playlistId) }, activate = true)
            return@launch
        }
        withContext(Dispatchers.IO) { playlistRepo.setActive(playlistId) }
        reloadPlaylists()
        closePlaylists()
        sync.refreshIfNeeded(playlistId)
    }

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
