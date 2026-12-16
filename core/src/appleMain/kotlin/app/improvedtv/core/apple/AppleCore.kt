package app.improvedtv.core.apple

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.CategoryFilter
import app.improvedtv.core.catalog.DisplayNames
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.db.DriverFactory
import app.improvedtv.core.db.createDatabase
import app.improvedtv.core.epg.EpgIds
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.EpgSync
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.player.PlayerSettings
import app.improvedtv.core.playlist.PlaylistForm
import app.improvedtv.core.playlist.PlaylistFormState
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.playlist.SavedPlaylist
import app.improvedtv.core.secret.KeychainSecretStore
import app.improvedtv.core.session.ManualLoad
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

sealed interface AddResult {
    data class Added(val playlistId: Long) : AddResult
    data class Rejected(val message: String) : AddResult
}

/** Abonnement à un état observé depuis Swift : à annuler quand l'écran disparaît. */
interface Cancellable {
    fun cancel()
}

/**
 * Façade du cœur pour l'app Apple TV (étape 1, tâche 4) : tout ce qu'il faut à SwiftUI, sans générique ni flux Kotlin.
 * La base vit dans `Caches` (le seul stockage local d'une app tvOS hors des ~500 Ko de réglages) : si tvOS la vide, la
 * playlist redevient « incomplète » et se recharge au lancement (règle des chargements bloquants).
 */
@OptIn(ExperimentalAtomicApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)
class AppleCore(databaseDirectory: String = defaultDatabaseDirectory()) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http by lazy { createHttpClient() }
    val clientFor: (XtreamCredentials) -> XtreamClient = { XtreamClient(it, http) }
    val nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds }

    val db = createDatabase(DriverFactory(databaseDirectory))
    private val secrets = KeychainSecretStore()
    val playlistRepo = PlaylistRepository(db, nowEpochSeconds)
    val catalogStore = CatalogStore(db)
    val epgStore = EpgStore(db)
    val languages = LanguageSettings(db)
    val filter = CategoryFilter(catalogStore, languages)
    val userData = UserDataStore(db, nowEpochSeconds)
    val playlists = PlaylistService(playlistRepo, secrets, catalogStore, userData, epgStore)
    val playerSettings = PlayerSettings(db, scope)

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

    fun watchPlaylists(dispatcher: CoroutineDispatcher = Dispatchers.Main, onChange: (List<SavedPlaylist>?) -> Unit): Cancellable =
        watch(session.playlistsState, dispatcher, onChange)

    fun watchManualLoad(dispatcher: CoroutineDispatcher = Dispatchers.Main, onChange: (ManualLoad?) -> Unit): Cancellable =
        watch(session.manualLoad, dispatcher, onChange)

    fun watchShowPlaylists(dispatcher: CoroutineDispatcher = Dispatchers.Main, onChange: (Boolean) -> Unit): Cancellable =
        watch(session.showPlaylists, dispatcher, onChange)

    /** Change quand les langues ou les décisions changent : les listes se relisent. */
    fun watchCatalogVersion(dispatcher: CoroutineDispatcher = Dispatchers.Main, onChange: (Long) -> Unit): Cancellable =
        watch(catalogVersion, dispatcher, onChange)

    private fun <T> watch(flow: StateFlow<T>, dispatcher: CoroutineDispatcher, onChange: (T) -> Unit): Cancellable {
        val job = CoroutineScope(SupervisorJob() + dispatcher).launch { flow.collect { onChange(it) } }
        return object : Cancellable {
            override fun cancel() = job.cancel()
        }
    }

    // ------------------------------------------------------------------ playlists

    /**
     * Ajout d'une playlist : compte vérifié, enregistrement (mot de passe dans le trousseau), puis chargement bloquant ;
     * elle devient active une fois tout chargé. [address] peut être l'adresse complète `get.php?…`.
     */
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
        val nowNext = epgStore.nowNext(playlistId, items.mapNotNull { it.epgChannelId }, nowEpochSeconds())
        val rules = languages.rules()
        val favoriteSet = favorites.toSet()
        return items.map { item ->
            val name = DisplayNames.clean(item.name, rules)
            val now = item.epgChannelId?.let { nowNext[EpgIds.normalize(it)]?.now }
            ChannelItem(item.id, name.title, name.quality, item.imageUrl, item.epgChannelId, item.id in favoriteSet, now?.title, now?.startEpochSeconds, now?.stopEpochSeconds)
        }
    }

    fun setFavorite(playlistId: Long, streamId: Long, favorite: Boolean) =
        userData.setFavorite(playlistId, CatalogKind.LIVE, streamId, favorite)

    /** Formats permis par playlist, lus une fois par lancement (pas un appel au fournisseur à chaque zap). */
    private val allowedFormats = AtomicReference<Map<Long, Set<OutputFormat>>>(emptyMap())

    /** Adresse du direct en M3U8 (le seul format qu'AVPlayer lit) ; null si le fournisseur ne le propose pas. */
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
