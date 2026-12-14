package app.improvedtv.feature.playlist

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

/** Réglages > Playlists : choisir l'active, supprimer (avec confirmation), en ajouter une. */
class PlaylistsViewModel(private val c: AppContainer) : ViewModel() {
    val playlists: StateFlow<List<SavedPlaylist>> = c.playlistsState
        .map { it.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, c.playlistsState.value.orEmpty())

    private val _pendingDelete = MutableStateFlow<SavedPlaylist?>(null)
    val pendingDelete: StateFlow<SavedPlaylist?> = _pendingDelete.asStateFlow()

    init {
        viewModelScope.launch { c.reloadPlaylists() }
    }

    fun select(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.playlistRepo.setActive(id) }
            c.reloadPlaylists()
            c.appScope.launch { c.sync.refreshIfNeeded(id) }
        }
    }

    /** Ressaisie du mot de passe (perdu après une restauration, ou changé chez le fournisseur), puis rechargement si besoin. */
    fun updatePassword(id: Long, password: String): Job = viewModelScope.launch {
        if (password.isEmpty()) return@launch
        withContext(Dispatchers.IO) { c.playlists.updatePassword(id, password) }
        c.appScope.launch { c.sync.refreshIfNeeded(id) }
    }

    fun requestDelete(id: Long) {
        _pendingDelete.value = playlists.value.firstOrNull { it.id == id }
    }

    fun cancelDelete() {
        _pendingDelete.value = null
    }

    /** Attend la fin d'un rechargement en cours de cette playlist (verrou du coordinateur), puis efface tout. */
    fun confirmDelete() {
        val target = _pendingDelete.value ?: return
        _pendingDelete.value = null
        viewModelScope.launch {
            c.sync.deletePlaylist(target.id)
            c.reloadPlaylists()
        }
    }
}
