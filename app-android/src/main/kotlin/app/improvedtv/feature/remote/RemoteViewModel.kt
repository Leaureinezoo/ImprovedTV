package app.improvedtv.feature.remote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.remote.DeviceIdentities
import app.improvedtv.core.remote.DeviceIdentity
import app.improvedtv.core.remote.RemoteState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Réglages > Gestion à distance (et « Ajouter à distance » au premier lancement). */
class RemoteViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<RemoteState> = c.remote.state

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()

    fun enable() = run { c.remote.enable() }

    fun changeCode() = run { c.remote.resetIdentity() }

    fun disable() = run { c.remote.disable() }

    /** Adresse du code QR : la page de gestion, déjà déverrouillée (le code reste après « # », jamais envoyé au service). */
    fun pageUrl(identity: DeviceIdentity): String = "${c.remoteBaseUrl}/#id=${identity.id}&code=${DeviceIdentities.format(identity.code)}"

    fun formatCode(code: String): String = DeviceIdentities.format(code)

    /** Pendant que l'écran est ouvert : vérification toutes les 5 s (la playlist ajoutée sur la page arrive vite). */
    suspend fun pollWhileVisible() {
        while (true) {
            delay(POLL_MS)
            if (state.value.enabled) c.remote.syncNow()
        }
    }

    private fun run(action: suspend () -> Any?) {
        if (_busy.value) return
        _busy.value = true
        _problem.value = null
        viewModelScope.launch {
            try {
                if (!state.value.configured) {
                    _problem.value = "Le service de gestion à distance n'est pas encore en ligne."
                } else {
                    action()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _problem.value = e.message ?: "Service de gestion à distance injoignable : réessaie dans un instant."
            } finally {
                _busy.value = false
            }
        }
    }

    private companion object {
        const val POLL_MS = 5_000L
    }
}
