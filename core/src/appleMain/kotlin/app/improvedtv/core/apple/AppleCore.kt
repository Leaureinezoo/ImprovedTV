package app.improvedtv.core.apple

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogSearch
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.CategoryFilter
import app.improvedtv.core.catalog.DisplayNames
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.catalog.Zapper
import app.improvedtv.core.db.DriverFactory
import app.improvedtv.core.db.createDatabase
import app.improvedtv.core.epg.EpgIds
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.EpgSync
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.player.AspectMode
import app.improvedtv.core.player.PlayerSettings
import app.improvedtv.core.player.SubtitleBackground
import app.improvedtv.core.player.SubtitleColor
import app.improvedtv.core.player.SubtitleSize
import app.improvedtv.core.playlist.PlaylistForm
import app.improvedtv.core.playlist.PlaylistFormState
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.playlist.SavedPlaylist
import app.improvedtv.core.secret.KeychainSecretStore
import app.improvedtv.core.secret.SecretStore
import app.improvedtv.core.backup.UserDataBackup
import app.improvedtv.core.remote.DeviceIdentities
import app.improvedtv.core.remote.DeviceIdentity
import app.improvedtv.core.remote.RemoteApi
import app.improvedtv.core.remote.RemoteState
import app.improvedtv.core.remote.RemoteSync
import app.improvedtv.core.remote.SecretIdentityStore
import app.improvedtv.core.session.ManualLoad
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.session.PlaylistSession
import app.improvedtv.core.sync.SyncCoordinator
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.AuthResult
import app.improvedtv.core.xtream.OutputFormat
import app.improvedtv.core.xtream.StreamUrls
import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.appleLiveFormat
import app.improvedtv.core.xtream.LiveSession
import app.improvedtv.core.xtream.createHttpClient
import app.improvedtv.core.xtream.describeAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock

/** Catégorie du direct à afficher ([AppleCore.FAVORITES] pour les favoris). */
data class LiveCategoryItem(val id: String, val name: String)

/** Ligne de chaîne : nom nettoyé, badge de qualité, logo, programme en cours. */
data class ChannelItem(
    val id: Long,
    val title: String,
    val quality: String?,
    val logoUrl: String?,
    val epgChannelId: String?,
    val isFavorite: Boolean,
    val nowTitle: String?,
    val nowStartEpochSeconds: Long?,
    val nowStopEpochSeconds: Long?,
)

/**
 * Style des sous-titres pour les lecteurs Apple : indices des choix, taille relative (100 = normale), couleurs en ARGB.
 * [hasBackground] faux : pas de fond, les lettres ont un contour sombre.
 */
data class SubtitleStyle(
    val size: Int,
    val color: Int,
    val background: Int,
    val relativeSizePercent: Int,
    val colorArgb: Long,
    val backgroundArgb: Long,
    val hasBackground: Boolean,
)

/** Programme d'une chaîne (heures en secondes depuis 1970). */
data class ProgrammeLine(val title: String, val startEpochSeconds: Long, val stopEpochSeconds: Long, val description: String?)

/** Une étape d'un chargement : [status] = pending, running, done, unavailable ou failed. */
data class StepLine(val label: String, val status: String, val reason: String?)

sealed interface AddResult {
    data class Added(val playlistId: Long) : AddResult
    data class Rejected(val message: String) : AddResult
}

/** Abonnement à un état observé depuis Swift : à annuler quand l'écran disparaît. */
interface WatchHandle {
    fun cancel()
}

/**
 * Façade du cœur pour l'app Apple TV (étape 1, tâche 4) : tout ce qu'il faut à SwiftUI, sans générique ni flux Kotlin.
 * La base vit dans `Caches` (le seul stockage local d'une app tvOS hors des ~500 Ko de réglages) : si tvOS la vide, la
 * playlist redevient « incomplète » et se recharge au lancement (règle des chargements bloquants).
 */
@OptIn(ExperimentalAtomicApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)
class AppleCore(databaseDirectory: String, remoteBaseUrl: String, internal val secrets: SecretStore) {
    /** Dans l'app : mots de passe et identité de l'appareil dans le trousseau. */
    constructor(databaseDirectory: String, remoteBaseUrl: String) : this(databaseDirectory, remoteBaseUrl, KeychainSecretStore())

    /** Répartiteur des observations (fil principal pour SwiftUI ; réglable par les tests). */
    var watchDispatcher: CoroutineDispatcher = Dispatchers.Main

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http by lazy { createHttpClient() }
    val clientFor: (XtreamCredentials) -> XtreamClient = { XtreamClient(it, http) }
    val nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds }

    init {
        // SQLite n'ouvre pas une base dans un dossier qui n'existe pas encore.
        NSFileManager.defaultManager.createDirectoryAtPath(databaseDirectory, withIntermediateDirectories = true, attributes = null, error = null)
    }

    val db = createDatabase(DriverFactory(databaseDirectory))
    val playlistRepo = PlaylistRepository(db, nowEpochSeconds)
    val catalogStore = CatalogStore(db)
    val epgStore = EpgStore(db)
    val languages = LanguageSettings(db)
    val filter = CategoryFilter(catalogStore, languages)
    val userData = UserDataStore(db, nowEpochSeconds)
    val playlists = PlaylistService(playlistRepo, secrets, catalogStore, userData, epgStore)
    val playerSettings = PlayerSettings(db, scope)
    val catalogSearch = CatalogSearch(db, languages)

    val sync = SyncCoordinator(
        playlists,
        CatalogSync(catalogStore, languages, nowEpochSeconds),
        EpgSync(db, epgStore, languages, Path(databaseDirectory), nowEpochSeconds),
        catalogStore,
        epgStore,
        clientFor,
        nowEpochSeconds,
    )

    private val catalogVersion = MutableStateFlow(0L)

    val session = PlaylistSession(
        db, Path(databaseDirectory), sync, playlistRepo, playlists, catalogStore, epgStore, languages, filter, scope,
        onCatalogChanged = { catalogVersion.update { it + 1 } },
    )

    // ------------------------------------------------------------------ observation depuis Swift

    fun watchPlaylists(onChange: (List<SavedPlaylist>?) -> Unit): WatchHandle = watch(session.playlistsState, onChange)

    fun watchManualLoad(onChange: (ManualLoad?) -> Unit): WatchHandle = watch(session.manualLoad, onChange)

    fun watchShowPlaylists(onChange: (Boolean) -> Unit): WatchHandle = watch(session.showPlaylists, onChange)

    /** Change quand les langues ou les décisions changent : les listes se relisent. */
    fun watchCatalogVersion(onChange: (Long) -> Unit): WatchHandle = watch(catalogVersion, onChange)

    fun watchRemote(onChange: (RemoteState) -> Unit): WatchHandle = watch(remote.state, onChange)

    internal fun <T> watchFlow(flow: StateFlow<T>, onChange: (T) -> Unit): WatchHandle = watch(flow, onChange)

    private fun <T> watch(flow: StateFlow<T>, onChange: (T) -> Unit): WatchHandle {
        val job = CoroutineScope(SupervisorJob() + watchDispatcher).launch { flow.collect { onChange(it) } }
        return object : WatchHandle {
            override fun cancel() = job.cancel()
        }
    }

    // ------------------------------------------------------------------ démarrage et gestion à distance

    /** Gestion à distance : identifiant et code de l'appareil, synchronisation au lancement puis toutes les 10 minutes. */
    val remote = RemoteSync(
        api = remoteBaseUrl.trim().takeIf { it.startsWith("https://") }?.let { RemoteApi(it, http) },
        identityStore = SecretIdentityStore(secrets),
        secrets = secrets,
        db = db,
        session = session,
        playlists = playlists,
        playlistRepo = playlistRepo,
        nowEpochSeconds = nowEpochSeconds,
    )
    private val remoteBase = remoteBaseUrl.trim().trimEnd('/')

    /** Au lancement : base reconstruite depuis la copie si tvOS a vidé le cache, ménage, synchro à distance. */
    fun startup(backupJson: String?) {
        UserDataBackup.restoreIfEmpty(db, backupJson)
        session.startup()
        remote.start(scope)
    }

    /** Copie à garder dans UserDefaults (≤ 400 Ko). */
    fun exportBackup(): String = UserDataBackup.export(db)

    @Throws(Exception::class)
    suspend fun enableRemote(): DeviceIdentity = remote.enable()

    @Throws(Exception::class)
    suspend fun syncRemoteNow() = remote.syncNow()

    /** Adresse ouverte par le code QR : la page de gestion, déjà déverrouillée (le code n'est jamais envoyé au service). */
    fun remotePageUrl(identity: DeviceIdentity): String = "$remoteBase/#id=${identity.id}&code=${DeviceIdentities.format(identity.code)}"

    fun formatCode(code: String): String = DeviceIdentities.format(code)

    /** La playlist active n'est pas encore chargée en entier (ajoutée à distance, par exemple) : chargement bloquant. */
    fun loadActiveIfIncomplete() {
        val active = playlistRepo.active() ?: return
        if (session.manualLoad.value != null || sync.isComplete(active.id)) return
        session.startManualLoad(active.id, session.missingSteps(active.id), activate = true)
    }

    /** Étapes d'un chargement, prêtes à afficher. */
    fun stepLines(load: ManualLoad): List<StepLine> = load.progress.map { (step, progress) ->
        StepLine(
            label = when (step) {
                SyncStep.LIVE -> "Direct"
                SyncStep.GUIDE -> "Guide TV"
                SyncStep.MOVIES -> "Films"
                SyncStep.SERIES -> "Séries"
            },
            status = progress.status.name.lowercase(),
            reason = progress.reason,
        )
    }

    // ------------------------------------------------------------------ réglages

    /** Calage de la fréquence de la télé au passage en plein écran (réglage partagé avec Android). */
    fun frameRateMatching(): Boolean = playerSettings.prefs.value.frameRateMatching

    fun setFrameRateMatching(enabled: Boolean) {
        playerSettings.update { it.copy(frameRateMatching = enabled) }
    }

    /** Format de l'image (0 ajusté, 1 remplir, 2 16:9, 3 4:3) et aperçu en direct, partagés avec Android. */
    fun aspect(): Int = playerSettings.prefs.value.aspect.ordinal

    fun aspectChoices(): List<String> = AspectMode.entries.map { it.label }

    @Throws(Exception::class)
    suspend fun setAspect(index: Int) {
        playerSettings.update { prefs -> prefs.copy(aspect = AspectMode.entries.getOrElse(index) { prefs.aspect }) }.join()
    }

    fun previewEnabled(): Boolean = playerSettings.prefs.value.previewEnabled

    @Throws(Exception::class)
    suspend fun setPreviewEnabled(enabled: Boolean) {
        playerSettings.update { it.copy(previewEnabled = enabled) }.join()
    }

    /** Sous-titres (réglage partagé avec Android) : taille, couleur des lettres, fond. */
    fun subtitleStyle(): SubtitleStyle {
        val prefs = playerSettings.prefs.value.subtitles
        return SubtitleStyle(
            size = prefs.size.ordinal,
            color = prefs.color.ordinal,
            background = prefs.background.ordinal,
            relativeSizePercent = when (prefs.size) {
                SubtitleSize.SMALL -> 75
                SubtitleSize.MEDIUM -> 100
                SubtitleSize.LARGE -> 130
            },
            colorArgb = prefs.color.argb,
            backgroundArgb = prefs.background.argb ?: 0L,
            hasBackground = prefs.background.argb != null,
        )
    }

    /** Libellés d'un réglage : 0 taille, 1 couleur des lettres, 2 fond. */
    fun subtitleChoices(setting: Int): List<String> = when (setting) {
        0 -> SubtitleSize.entries.map { it.label }
        1 -> SubtitleColor.entries.map { it.label }
        else -> SubtitleBackground.entries.map { it.label }
    }

    /** Change un réglage des sous-titres (0 taille, 1 couleur, 2 fond) et attend qu'il soit enregistré. */
    @Throws(Exception::class)
    suspend fun setSubtitle(setting: Int, index: Int) {
        playerSettings.update { prefs ->
            val s = prefs.subtitles
            prefs.copy(
                subtitles = when (setting) {
                    0 -> s.copy(size = SubtitleSize.entries.getOrElse(index) { s.size })
                    1 -> s.copy(color = SubtitleColor.entries.getOrElse(index) { s.color })
                    else -> s.copy(background = SubtitleBackground.entries.getOrElse(index) { s.background })
                },
            )
        }.join()
    }

    @Throws(Exception::class)
    suspend fun disableRemote() = remote.disable()

    /** Nouvel identifiant et nouveau code : l'ancien ne permet plus rien. */
    @Throws(Exception::class)
    suspend fun resetRemote(): DeviceIdentity = remote.resetIdentity()

    // ------------------------------------------------------------------ playlists

    /**
     * Ajout d'une playlist : compte vérifié, enregistrement (mot de passe dans le trousseau), puis chargement bloquant ;
     * elle devient active une fois tout chargé. [address] peut être l'adresse complète `get.php?…`.
     */
    @Throws(Exception::class)
    suspend fun addPlaylist(name: String, address: String, username: String, password: String): AddResult {
        val state = PlaylistForm.onAddressPasted(PlaylistFormState(name = name, username = username, password = password), address)
        PlaylistForm.problem(state)?.let { return AddResult.Rejected(it) }
        val server = XtreamAddressParser.parse(state.address)?.server ?: return AddResult.Rejected("Adresse du serveur invalide.")
        val credentials = XtreamCredentials(server, state.username.trim(), state.password)
        return try {
            val auth = withContext(Dispatchers.IO) { clientFor(credentials).authenticate() }
            if (auth !is AuthResult.Success) return AddResult.Rejected(describeAuth(auth))
            val id = withContext(Dispatchers.IO) { playlists.add(PlaylistForm.displayName(state, server), server, credentials.username, credentials.password) }
            session.startManualLoad(id, activate = true)
            session.reloadPlaylists()
            AddResult.Added(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AddResult.Rejected("Impossible d'enregistrer la playlist : ${e.message ?: e::class.simpleName}")
        }
    }

    /** Vrai si la playlist a été chargée en entier au moins une fois. */
    fun isComplete(playlistId: Long): Boolean = sync.isComplete(playlistId)

    // ------------------------------------------------------------------ direct

    /** Favoris en tête (s'il y en a), puis les catégories montrées (langues, réglage « sans langue », choix manuels). */
    fun liveCategories(playlistId: Long): List<LiveCategoryItem> = buildList {
        if (userData.favorites(playlistId, CatalogKind.LIVE).isNotEmpty()) add(LiveCategoryItem(FAVORITES, "Favoris"))
        filter.shown(playlistId, CatalogKind.LIVE).forEach { add(LiveCategoryItem(it.id, it.name)) }
    }

    fun channels(playlistId: Long, categoryId: String, offset: Int, limit: Int): List<ChannelItem> {
        val favorites = userData.favorites(playlistId, CatalogKind.LIVE)
        val items: List<ItemRow> = if (categoryId == FAVORITES) {
            catalogStore.itemsByIds(playlistId, CatalogKind.LIVE, favorites).drop(offset).take(limit)
        } else {
            catalogStore.items(playlistId, CatalogKind.LIVE, categoryId, offset.toLong(), limit.toLong())
        }
        return channelItems(playlistId, items)
    }

    /** Films, séries, recherche, programme (étape 2). */
    val vod: AppleVod by lazy { AppleVod(this) }

    /** Playlists, code de protection, contrôle parental, modification (étape 3). */
    val playlistsUi: ApplePlaylists by lazy { ApplePlaylists(this) }

    /** Réglages > Langues (étape 3). */
    val languagesUi: AppleLanguages by lazy { AppleLanguages(this) }

    /** Langues ou choix changés : les listes se relisent. */
    internal fun notifyCatalogChanged() = catalogVersion.update { it + 1 }

    /** [withGuide] faux : sans programme en cours (recherche : ne dépend pas du guide, ni d'un chargement en cours). */
    internal fun channelItemsByIds(playlistId: Long, ids: List<Long>, withGuide: Boolean = true): List<ChannelItem> =
        channelItems(playlistId, catalogStore.itemsByIds(playlistId, CatalogKind.LIVE, ids), withGuide)

    private fun channelItems(playlistId: Long, items: List<ItemRow>, withGuide: Boolean = true): List<ChannelItem> {
        val nowNext = if (withGuide) epgStore.nowNext(playlistId, items.mapNotNull { it.epgChannelId }, nowEpochSeconds()) else emptyMap()
        val rules = languages.rules()
        val favoriteSet = userData.favorites(playlistId, CatalogKind.LIVE).toSet()
        return items.map { item ->
            val name = DisplayNames.clean(item.name, rules)
            val now = item.epgChannelId?.let { nowNext[EpgIds.normalize(it)]?.now }
            ChannelItem(item.id, name.title, name.quality, item.imageUrl, item.epgChannelId, item.id in favoriteSet, now?.title, now?.startEpochSeconds, now?.stopEpochSeconds)
        }
    }

    /** Chaîne précédente ou suivante dans la catégorie (zapping, en boucle). */
    fun zap(playlistId: Long, categoryId: String, fromStreamId: Long, forward: Boolean): ChannelItem? {
        val ids = if (categoryId == FAVORITES) {
            catalogStore.itemsByIds(playlistId, CatalogKind.LIVE, userData.favorites(playlistId, CatalogKind.LIVE)).map { it.id }
        } else {
            catalogStore.items(playlistId, CatalogKind.LIVE, categoryId, 0, Int.MAX_VALUE.toLong()).map { it.id }
        }
        val target = (if (forward) Zapper.next(ids, fromStreamId) else Zapper.previous(ids, fromStreamId)) ?: return null
        return channelItems(playlistId, catalogStore.itemsByIds(playlistId, CatalogKind.LIVE, listOf(target))).firstOrNull()
    }

    /** Programme en cours et suivant d'une chaîne (fiche et bandeau). */
    fun nowNext(playlistId: Long, epgChannelId: String?): List<ProgrammeLine> {
        val id = epgChannelId ?: return emptyList()
        val nn = epgStore.nowNext(playlistId, listOf(id), nowEpochSeconds())[EpgIds.normalize(id)] ?: return emptyList()
        return listOfNotNull(nn.now, nn.next).map { ProgrammeLine(it.title, it.startEpochSeconds, it.stopEpochSeconds, it.description) }
    }

    fun isFavoriteChannel(playlistId: Long, streamId: Long): Boolean = streamId in userData.favorites(playlistId, CatalogKind.LIVE)

    fun setFavorite(playlistId: Long, streamId: Long, favorite: Boolean) =
        userData.setFavorite(playlistId, CatalogKind.LIVE, streamId, favorite)

    /** Formats permis par playlist, lus une fois par lancement (pas un appel au fournisseur à chaque zap). */
    private val allowedFormats = AtomicReference<Map<Long, Set<OutputFormat>>>(emptyMap())

    /** Adresse du direct en M3U8 (le seul format qu'AVPlayer lit) ; null si le fournisseur ne le propose pas. */
    @Throws(Exception::class)
    suspend fun liveUrl(playlistId: Long, streamId: Long): String? = withContext(Dispatchers.IO) {
        val credentials = session.credentials(playlistId) ?: return@withContext null
        val allowed = allowedFormats.load()[playlistId] ?: runCatching {
            (clientFor(credentials).authenticate() as? AuthResult.Success)?.account?.allowedOutputFormats
        }.getOrNull().orEmpty().also { formats ->
            while (true) {
                val current = allowedFormats.load()
                if (allowedFormats.compareAndSet(current, current + (playlistId to formats))) break
            }
        }
        val format = appleLiveFormat(allowed) ?: return@withContext null
        StreamUrls.live(credentials, streamId, format)
    }

    /** Adresse de session à donner au lecteur ; à redemander à chaque réouverture ([LiveSession]). */
    @Throws(Exception::class)
    suspend fun openLiveSession(url: String): String = withContext(Dispatchers.IO) { LiveSession.open(http, url) }

    companion object {
        const val FAVORITES = "__favoris__"

        /** `Library/Caches/ImprovedTV` : créé au besoin. */
        fun defaultDatabaseDirectory(): String {
            val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
            val dir = "$caches/ImprovedTV"
            NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
            return dir
        }
    }
}
