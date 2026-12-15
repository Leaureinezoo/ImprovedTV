package app.improvedtv.security

import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistSecrets
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.core.secret.SecretStore

/** Résultat d'une saisie du code. */
sealed interface PinCheck {
    data object Ok : PinCheck
    data class Wrong(val attemptsLeft: Int) : PinCheck
    data class Locked(val secondsLeft: Long) : PinCheck
}

/**
 * Protection d'une playlist par un code (révision du 15/12) : niveau en base, empreinte du code et essais faux dans le
 * trousseau. Après 5 essais faux, 30 s d'attente, même après un redémarrage de l'app.
 */
class PlaylistProtection(
    private val repo: PlaylistRepository,
    private val secrets: SecretStore,
    private val nowEpochSeconds: () -> Long,
) {
    /** Protège [id] avec [pin] au niveau [level] (PROTECTED ou PARENTAL). */
    fun protect(id: Long, level: ProtectionLevel, pin: String) {
        require(level != ProtectionLevel.NONE) { "Pour retirer la protection : unprotect" }
        secrets.put(PlaylistSecrets.pinKey(id), PinHasher.hash(pin))
        secrets.remove(PlaylistSecrets.attemptsKey(id))
        repo.setProtection(id, level)
    }

    fun check(id: Long, pin: String): PinCheck {
        val now = nowEpochSeconds()
        val (failures, lockedUntil) = attempts(id)
        if (lockedUntil > now) return PinCheck.Locked(lockedUntil - now)
        val stored = secrets.get(PlaylistSecrets.pinKey(id)) ?: return PinCheck.Ok
        if (PinHasher.verify(pin, stored)) {
            secrets.remove(PlaylistSecrets.attemptsKey(id))
            return PinCheck.Ok
        }
        val count = failures + 1
        return if (count >= MAX_ATTEMPTS) {
            saveAttempts(id, 0, now + LOCK_SECONDS)
            PinCheck.Locked(LOCK_SECONDS)
        } else {
            saveAttempts(id, count, 0)
            PinCheck.Wrong(MAX_ATTEMPTS - count)
        }
    }

    /** Retire la protection si [pin] est le bon code. */
    fun unprotect(id: Long, pin: String): PinCheck {
        val result = check(id, pin)
        if (result == PinCheck.Ok) {
            repo.setProtection(id, ProtectionLevel.NONE)
            secrets.remove(PlaylistSecrets.pinKey(id))
        }
        return result
    }

    private fun attempts(id: Long): Pair<Int, Long> {
        val parts = secrets.get(PlaylistSecrets.attemptsKey(id))?.split(':') ?: return 0 to 0L
        return (parts.getOrNull(0)?.toIntOrNull() ?: 0) to (parts.getOrNull(1)?.toLongOrNull() ?: 0L)
    }

    private fun saveAttempts(id: Long, failures: Int, lockedUntil: Long) =
        secrets.put(PlaylistSecrets.attemptsKey(id), "$failures:$lockedUntil")

    private companion object {
        const val MAX_ATTEMPTS = 5
        const val LOCK_SECONDS = 30L
    }
}
