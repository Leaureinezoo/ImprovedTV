package app.improvedtv.feature.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.playlist.PlaylistForm
import app.improvedtv.core.playlist.PlaylistFormState
import app.improvedtv.core.xtream.AccountStatus
import app.improvedtv.core.xtream.AuthResult
import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.xtream.XtreamCredentials
import kotlinx.coroutines.CancellationException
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

    /** Playlist enregistrée et active ; son chargement (bloquant) est mené par l'app, pas par cet écran. */
    data object Ready : AddStatus
}

/**
 * Ajout d'une playlist : vérification du compte, enregistrement (mot de passe dans le trousseau), premier chargement.
 * Révision du 15/12 : le chargement des quatre étapes est un chargement manuel bloquant (écran de chargement) ; en
 * échec, la playlist est gardée et l'écran propose « Réessayer » ou « Playlists ».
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

    /** Écran quitté ou resservi : formulaire vidé (mot de passe compris), retour à la saisie (relecture finale C2). */
    fun reset() {
        _form.value = PlaylistFormState()
        _status.value = AddStatus.Editing
    }

    fun submit() {
        if (_status.value is AddStatus.Checking) return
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
        if (auth !is AuthResult.Success) return AddStatus.Rejected(describeAuth(auth))

        val id = withContext(Dispatchers.IO) {
            c.playlists.add(PlaylistForm.displayName(state, credentials.server), credentials.server, credentials.username, credentials.password)
        }
        // L'écran de chargement couvre l'app ; la playlist ne devient active qu'une fois tout chargé (relecture finale I3).
        c.startManualLoad(id, activate = true)
        c.reloadPlaylists()
        return AddStatus.Ready
    }
}

/** Message pour un compte refusé ou injoignable (ajout et modification d'une playlist). */
internal fun describeAuth(result: AuthResult): String = when (result) {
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
