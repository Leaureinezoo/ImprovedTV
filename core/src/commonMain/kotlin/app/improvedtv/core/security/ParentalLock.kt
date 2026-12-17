package app.improvedtv.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Contrôle parental (révision du 15/12) : playlists déverrouillées par leur code pendant cette session. Tout est
 * reverrouillé au retour dans l'app après plus d'1 minute en arrière-plan ; ouvrir une playlist depuis l'écran
 * Playlists la reverrouille aussi (le code est demandé à chaque accès).
 */
class ParentalLock(private val nowMillis: () -> Long) {
    private val unlocked = MutableStateFlow<Set<Long>>(emptySet())
    private var backgroundSince: Long? = null

    /** Playlists déverrouillées, pour que l'écran se recompose à chaque changement. */
    val unlockedPlaylists: StateFlow<Set<Long>> = unlocked.asStateFlow()

    fun isUnlocked(id: Long): Boolean = id in unlocked.value

    fun unlock(id: Long) = unlocked.update { it + id }

    fun lock(id: Long) = unlocked.update { it - id }

    /** Tout reverrouiller (l'utilisateur quitte l'app). */
    fun lockAll() {
        unlocked.value = emptySet()
    }

    fun onAppBackground() {
        backgroundSince = nowMillis()
    }

    fun onAppForeground() {
        val since = backgroundSince ?: return
        backgroundSince = null
        if (nowMillis() - since > RELOCK_AFTER_MS) unlocked.value = emptySet()
    }

    private companion object {
        const val RELOCK_AFTER_MS = 60_000L
    }
}
