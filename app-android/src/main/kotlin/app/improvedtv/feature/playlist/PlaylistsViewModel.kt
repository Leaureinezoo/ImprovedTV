package app.improvedtv.feature.playlist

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
data class PlaylistRow(val id: Long, val name: String, val active: Boolean, val status: String, val incomplete: Boolean)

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

    fun open(id: Long) {
        c.openPlaylist(id)
    }

    /** « Réessayer » : chargement bloquant de ce qui manque. */
    fun retry(id: Long) {
        c.startManualLoad(id, c.missingSteps(id))
    }

    private fun row(p: SavedPlaylist): PlaylistRow {
        val complete = c.sync.isComplete(p.id)
        val status = if (complete) {
            val ago = c.sync.lastLoadedAt(p.id)?.let { agoLabel(c.nowEpochSeconds() - it) }.orEmpty()
            if (p.isActive) "Active · chargée $ago" else "Chargée $ago".replaceFirstChar(Char::titlecase)
        } else {
            val missing = c.missingSteps(p.id)
            if (missing.size == SyncStep.entries.size) "Jamais chargée" else "Chargement incomplet : " + missing.joinToString(", ") { it.missingLabel() }
        }
        return PlaylistRow(p.id, p.name, p.isActive, status, incomplete = !complete)
    }

    /** Ressaisie du mot de passe (perdu après une restauration, ou changé chez le fournisseur), puis rechargement si besoin. */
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
