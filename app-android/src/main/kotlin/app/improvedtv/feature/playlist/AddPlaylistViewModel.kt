package app.improvedtv.feature.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.playlist.PlaylistForm
import app.improvedtv.core.playlist.PlaylistFormState
import app.improvedtv.core.sync.SyncState
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.xtream.AccountStatus
import app.improvedtv.core.xtream.AuthResult
import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.xtream.XtreamCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AddStatus {
    data object Editing : AddStatus
    data object Checking : AddStatus
    data class Rejected(val message: String) : AddStatus

    /** Premier chargement : l'écran de progression ne bloque que jusqu'à la fin du direct (spec 1c). */
    data class Loading(val step: SyncStep) : AddStatus
    data object Ready : AddStatus
}

/**
 * Ajout d'une playlist : vérification du compte, enregistrement (mot de passe dans le trousseau), premier chargement.
 * L'app s'ouvre dès que le direct est chargé ; guide, films et séries continuent en arrière-plan. Si le direct ne peut
 * pas être chargé, la playlist n'est pas gardée et la raison est affichée.
 */
class AddPlaylistViewModel(private val c: AppContainer) : ViewModel() {
    private val _form = MutableStateFlow(PlaylistFormState())
    val form: StateFlow<PlaylistFormState> = _form.asStateFlow()

    private val _status = MutableStateFlow<AddStatus>(AddStatus.Editing)
    val status: StateFlow<AddStatus> = _status.asStateFlow()

    fun onAddress(value: String) = edit { PlaylistForm.onAddressPasted(it, value) }
    fun onName(value: String) = edit { it.copy(name = value) }
    fun onUsername(value: String) = edit { it.copy(username = value) }
    fun onPassword(value: String) = edit { it.copy(password = value) }

    private fun edit(change: (PlaylistFormState) -> PlaylistFormState) {
        _form.update(change)
        if (_status.value is AddStatus.Rejected) _status.value = AddStatus.Editing
    }

    fun submit() {
        if (_status.value is AddStatus.Checking || _status.value is AddStatus.Loading) return
        val state = _form.value
        PlaylistForm.problem(state)?.let {
            _status.value = AddStatus.Rejected(it)
            return
        }
        val server = XtreamAddressParser.parse(state.address)?.server ?: return
        val credentials = XtreamCredentials(server, state.username.trim(), state.password)
        _status.value = AddStatus.Checking
        viewModelScope.launch {
            _status.value = try {
                addAndLoad(state, credentials)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AddStatus.Rejected("Impossible d'enregistrer la playlist : ${e.message ?: e::class.simpleName}")
            }
        }
    }

    private suspend fun addAndLoad(state: PlaylistFormState, credentials: XtreamCredentials): AddStatus {
        val auth = withContext(Dispatchers.IO) { c.clientFor(credentials).authenticate() }
        if (auth !is AuthResult.Success) return AddStatus.Rejected(describe(auth))

        val id = withContext(Dispatchers.IO) {
            c.playlists.add(PlaylistForm.displayName(state, credentials.server), credentials.server, credentials.username, credentials.password)
        }
        _status.value = AddStatus.Loading(SyncStep.LIVE)
        val outcome = CompletableDeferred<AddStatus>()
        // Toute la suite appartient à l'app, pas à l'écran : quitter l'écran ne laisse ni playlist à moitié ajoutée,
        // ni chargement abandonné. Le direct d'abord ; guide, films et séries seulement s'il a réussi.
        c.appScope.launch {
            c.sync.refresh(id, setOf(SyncStep.LIVE))
            if (c.catalogStore.state(id, CatalogKind.LIVE) == null) {
                val reason = (c.sync.state.value as? SyncState.Failed)?.reason ?: "chargement interrompu"
                c.sync.deletePlaylist(id)
                outcome.complete(AddStatus.Rejected("Impossible de charger les chaînes : $reason"))
                return@launch
            }
            c.playlistRepo.setActive(id)
            c.reloadPlaylists()
            outcome.complete(AddStatus.Ready)
            c.sync.refresh(id, setOf(SyncStep.GUIDE, SyncStep.MOVIES, SyncStep.SERIES))
        }
        val progress = viewModelScope.launch {
            c.sync.state.collect { s -> if (s is SyncState.Running && s.step == SyncStep.LIVE) _status.value = AddStatus.Loading(s.step) }
        }
        return try {
            outcome.await()
        } finally {
            progress.cancel()
        }
    }

    private fun describe(result: AuthResult): String = when (result) {
        is AuthResult.Success -> ""
        AuthResult.InvalidCredentials -> "Identifiant ou mot de passe refusé."
        is AuthResult.AccountUnavailable -> "Compte indisponible : " + when (result.status) {
            AccountStatus.EXPIRED -> "abonnement expiré."
            AccountStatus.BANNED -> "compte suspendu."
            AccountStatus.DISABLED -> "compte désactivé."
            else -> "statut inconnu."
        }
        is AuthResult.Unreachable -> "Serveur injoignable : ${result.reason}"
        is AuthResult.UnexpectedResponse -> "Réponse inattendue du serveur : ${result.reason}"
    }
}
