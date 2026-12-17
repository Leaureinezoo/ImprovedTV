package app.improvedtv.feature.playlist

import kotlinx.coroutines.CancellationException
import app.improvedtv.core.xtream.AuthResult
import app.improvedtv.core.xtream.describeAuth
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.security.PinCheck
import app.improvedtv.core.session.EditResult
import app.improvedtv.core.session.PlaylistEdit
import app.improvedtv.core.playlist.ProtectionLevel
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import app.improvedtv.core.sync.SyncStep
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.playlist.SavedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Une ligne de l'écran Playlists : nom et état (« Active · chargée il y a 2 h », « Chargement incomplet : films »…). */
data class PlaylistRow(
    val id: Long,
    val name: String,
    val active: Boolean,
    val status: String,
    val incomplete: Boolean,
    val protection: ProtectionLevel = ProtectionLevel.NONE,
)

/** Écran Playlists (révision du 15/12) : ouvrir, réessayer, modifier, supprimer (avec confirmation), en ajouter une. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistsViewModel(private val c: AppContainer) : ViewModel() {
    val playlists: StateFlow<List<SavedPlaylist>> = c.playlistsState
        .map { it.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, c.playlistsState.value.orEmpty())

    private val _pendingDelete = MutableStateFlow<SavedPlaylist?>(null)
    val pendingDelete: StateFlow<SavedPlaylist?> = _pendingDelete.asStateFlow()

    init {
        viewModelScope.launch { c.reloadPlaylists() }
    }

    /** Lignes de l'écran, relues à chaque rechargement (étapes) et changement de playlist. */
    val rows: StateFlow<List<PlaylistRow>> = combine(c.playlistsState, c.sync.state, c.manualLoad) { list, _, _ -> list.orEmpty() }
        .mapLatest { list -> withContext(Dispatchers.IO) { list.map(::row) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Contrôle parental : ouvrir depuis cet écran redemande toujours le code. */
    fun open(id: Long): Job {
        if (playlists.value.firstOrNull { it.id == id }?.protection == ProtectionLevel.PARENTAL) c.parentalLock.lock(id)
        return c.openPlaylist(id)
    }

    /** Flèche de retour de l'écran Playlists central : seulement vers une playlist active complète (relecture finale I3). */
    val canGoBack: StateFlow<Boolean> = rows.map { list -> list.any { it.active && !it.incomplete } }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun checkPin(id: Long, pin: String): PinCheck = c.protection.check(id, pin)

    /** Protège (ou change le niveau, même code) puis relit les playlists. */
    fun protect(id: Long, level: ProtectionLevel, pin: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.protection.protect(id, level, pin) }
            c.remote.rememberPin(id, pin) // la page de gestion déverrouillera la playlist avec ce code
            c.reloadPlaylists()
        }
    }

    fun unprotect(id: Long, pin: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.protection.unprotect(id, pin) }
            c.remote.rememberPin(id, null)
            c.reloadPlaylists()
        }
    }

    /** « Réessayer » : chargement bloquant de ce qui manque. */
    fun retry(id: Long) {
        c.startManualLoad(id, c.missingSteps(id))
    }

    private fun row(p: SavedPlaylist): PlaylistRow {
        val complete = c.sync.isComplete(p.id)
        val status = if (complete) {
            // Date du direct : un guide marqué périmé (langues changées) est daté 0.
            val loadedAt = c.catalogStore.state(p.id, app.improvedtv.core.catalog.CatalogKind.LIVE)?.syncedAtEpochSeconds
            val ago = loadedAt?.let { agoLabel(c.nowEpochSeconds() - it) }.orEmpty()
            if (p.isActive) "Active · chargée $ago" else "Chargée $ago".replaceFirstChar(Char::titlecase)
        } else {
            val missing = c.missingSteps(p.id)
            if (missing.size == SyncStep.entries.size) "Jamais chargée" else "Chargement incomplet : " + missing.joinToString(", ") { it.missingLabel() }
        }
        val shown = if (p.protection == ProtectionLevel.PARENTAL) "Contrôle parental · $status" else status
        return PlaylistRow(p.id, p.name, p.isActive, shown, incomplete = !complete, protection = p.protection)
    }

    /** Modification d'une playlist : règles partagées avec l'Apple TV (PlaylistSession.edit). */
    suspend fun save(id: Long, edit: PlaylistEdit): EditResult = c.session.edit(id, edit)

    fun updatePassword(id: Long, password: String): Job = viewModelScope.launch {
        if (password.isEmpty()) return@launch
        withContext(Dispatchers.IO) { c.playlists.updatePassword(id, password) }
        c.forgetCredentials(id)
        c.appScope.launch { c.sync.refreshIfNeeded(id) }
    }

    fun requestDelete(id: Long) {
        _pendingDelete.value = playlists.value.firstOrNull { it.id == id }
    }

    fun cancelDelete() {
        _pendingDelete.value = null
    }

    val deleting: StateFlow<Set<Long>> = c.deleting

    /** Attend la fin d'un rechargement en cours (verrou du coordinateur), puis efface tout ; menée par l'app. */
    fun confirmDelete() {
        val target = _pendingDelete.value ?: return
        _pendingDelete.value = null
        c.deletePlaylist(target)
    }
}

private fun SyncStep.missingLabel() = when (this) {
    SyncStep.LIVE -> "direct"
    SyncStep.GUIDE -> "guide TV"
    SyncStep.MOVIES -> "films"
    SyncStep.SERIES -> "séries"
}

/** « à l'instant », « il y a 5 min », « il y a 2 h », « il y a 3 j ». */
internal fun agoLabel(seconds: Long): String = when {
    seconds < 60 -> "à l'instant"
    seconds < 3_600 -> "il y a ${seconds / 60} min"
    seconds < 86_400 -> "il y a ${seconds / 3_600} h"
    else -> "il y a ${seconds / 86_400} j"
}
