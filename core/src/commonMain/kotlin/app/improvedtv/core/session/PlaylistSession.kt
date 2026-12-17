package app.improvedtv.core.session

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CategoryFilter
import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.playlist.Maintenance
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.playlist.SavedPlaylist
import app.improvedtv.core.sync.StepProgress
import app.improvedtv.core.sync.StepStatus
import app.improvedtv.core.sync.SyncCoordinator
import app.improvedtv.core.sync.SyncState
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.xtream.AuthResult
import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.describeAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Chargement lancé à la main (révision du 15/12) : il bloque l'app jusqu'au bout. [progress] : chaque étape et son
 * état (les étapes réussies restent acquises quand on réessaie) ; [failure] non nul : échec, en attente de
 * « Réessayer » ou « Playlists ».
 */
data class ManualLoad(
    val playlistId: Long,
    val title: String,
    val progress: Map<SyncStep, StepProgress>,
    val failure: String? = null,
    /** Vrai : la playlist devient active (et l'app s'ouvre) seulement quand tout est chargé (relecture finale I3). */
    val activate: Boolean = false,
) {
    val failedSteps: Set<SyncStep> get() = progress.filterValues { it.status == StepStatus.FAILED }.keys
}

/**
 * Session des playlists, partagée par Android et Apple TV : playlists enregistrées, chargements manuels bloquants,
 * ouverture, suppression, démarrage. Toutes les règles des révisions du 15/12 et de leur relecture finale.
 */
@OptIn(ExperimentalAtomicApi::class)
class PlaylistSession(
    private val db: ImprovedTVDatabase,
    private val cacheDir: Path,
    val sync: SyncCoordinator,
    private val playlistRepo: PlaylistRepository,
    private val playlists: PlaylistService,
    private val catalogStore: CatalogStore,
    private val epgStore: EpgStore,
    private val languages: LanguageSettings,
    private val filter: CategoryFilter,
    private val scope: CoroutineScope,
    /** Langues des catégories recalculées au démarrage : les listes doivent se relire. */
    private val onCatalogChanged: () -> Unit,
) {
    private val credentialsCache = AtomicReference<Map<Long, XtreamCredentials>>(emptyMap())

    /**
     * Identifiants d'une playlist, gardés en mémoire après le premier déchiffrement (trousseau coûteux à chaque aperçu
     * ou zap). À appeler hors du fil principal. Null si le mot de passe a disparu.
     */
    fun credentials(playlistId: Long): XtreamCredentials? =
        credentialsCache.load()[playlistId] ?: playlists.credentials(playlistId)?.also { c ->
            while (true) {
                val current = credentialsCache.load()
                if (credentialsCache.compareAndSet(current, current + (playlistId to c))) break
            }
        }

    /** Après un changement de mot de passe ou une suppression. */
    fun forgetCredentials(playlistId: Long) {
        while (true) {
            val current = credentialsCache.load()
            if (credentialsCache.compareAndSet(current, current - playlistId)) break
        }
    }

    private val _playlistsState = MutableStateFlow<List<SavedPlaylist>?>(null)

    /** Playlists enregistrées ; null tant qu'elles ne sont pas encore lues. */
    val playlistsState: StateFlow<List<SavedPlaylist>?> = _playlistsState.asStateFlow()

    suspend fun reloadPlaylists() = withContext(Dispatchers.IO) { _playlistsState.value = playlistRepo.all() }

    private val _deleting = MutableStateFlow<Set<Long>>(emptySet())

    /** Playlists dont la suppression est en cours (elle attend la fin d'un rechargement) : affichées « Suppression… ». */
    val deleting: StateFlow<Set<Long>> = _deleting.asStateFlow()

    /**
     * Suppression confirmée, menée par l'app (elle aboutit même si l'écran est quitté). Si c'était la playlist active,
     * une autre devient active — seulement une playlist complète : jamais d'accueil à moitié vide (relecture finale I3).
     */
    fun deletePlaylist(playlist: SavedPlaylist): Job = scope.launch {
        _deleting.update { it + playlist.id }
        try {
            sync.deletePlaylist(playlist.id)
            forgetCredentials(playlist.id)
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
    private val manualRunning = AtomicBoolean(false)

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
        return scope.launch {
            val observer = launch { sync.state.collect { state -> mergeProgress(steps, state) } }
            try {
                sync.refresh(playlistId, steps)
            } catch (e: Throwable) {
                manualRunning.store(false)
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
            manualRunning.store(false)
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

    /** Au lancement : ménage (données orphelines, guides temporaires), puis rechargement des parties périmées. */
    fun startup(): Job = scope.launch {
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
                onCatalogChanged()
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
    fun openPlaylist(playlistId: Long): Job = scope.launch {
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

    /**
     * Modification d'une playlist (révision du 15/12) : nom, adresse, identifiant, mot de passe (vide : gardé). Compte
     * changé (adresse, identifiant ou mot de passe) : vérifié avant d'enregistrer ; adresse ou identifiant changés :
     * rechargement bloquant de toute la playlist (son catalogue peut être celui d'un autre compte).
     */
    suspend fun edit(id: Long, edit: PlaylistEdit): EditResult {
        val current = withContext(Dispatchers.IO) { playlistRepo.all().firstOrNull { it.id == id } } ?: return EditResult.Rejected("Playlist introuvable.")
        val name = edit.name.trim()
        if (name.isEmpty()) return EditResult.Rejected("Donne un nom à la playlist.")
        val server = XtreamAddressParser.parse(edit.address.trim())?.server ?: return EditResult.Rejected("Adresse du serveur invalide.")
        val username = edit.username.trim()
        if (username.isEmpty()) return EditResult.Rejected("Identifiant manquant.")
        val oldPassword = withContext(Dispatchers.IO) { playlists.credentials(id)?.password }
        val password = edit.password.ifEmpty { oldPassword.orEmpty() }
        val accountMoved = server != current.server || username != current.username
        if (accountMoved || password != oldPassword) {
            val auth = try {
                withContext(Dispatchers.IO) { sync.clientFor(XtreamCredentials(server, username, password)).authenticate() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return EditResult.Rejected("Serveur injoignable : ${e.message ?: e::class.simpleName}")
            }
            if (auth !is AuthResult.Success) return EditResult.Rejected(describeAuth(auth))
        }
        withContext(Dispatchers.IO) {
            playlistRepo.update(id, name, server, username)
            if (password != oldPassword) playlists.updatePassword(id, password)
        }
        forgetCredentials(id)
        reloadPlaylists()
        if (accountMoved) startManualLoad(id)
        return EditResult.Saved
    }
}

/** Saisie de la fenêtre « Modifier » ; [password] vide : mot de passe gardé. */
data class PlaylistEdit(val name: String, val address: String, val username: String, val password: String)

sealed interface EditResult {
    data object Saved : EditResult
    data class Rejected(val message: String) : EditResult
}
