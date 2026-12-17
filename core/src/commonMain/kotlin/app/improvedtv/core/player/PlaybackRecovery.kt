package app.improvedtv.core.player

/** Ce que le lecteur doit faire après une erreur ou une fin de flux. */
sealed interface RecoveryAction {
    /** Rouvrir le même flux après [PlaybackRecovery.RECONNECT_DELAY_MS] ; [keepPosition] : à la dernière position (film). */
    data class Reconnect(val keepPosition: Boolean) : RecoveryAction

    /** Direct qui n'a jamais démarré : un essai dans l'autre format (TS ↔ M3U8). */
    data object OtherFormat : RecoveryAction

    /** Afficher l'erreur. */
    data object GiveUp : RecoveryAction

    /** Fin normale d'un film ou d'un épisode (épisode suivant, reprise effacée). */
    data object Finished : RecoveryAction
}

/**
 * Reprise après une coupure, mêmes règles sur Android et Apple TV (une instance par flux ouvert) :
 * - un direct qui n'a jamais démarré essaie une fois l'autre format, si l'appareil le permet ;
 * - une coupure après la première image : jusqu'à [MAX_RECONNECTIONS] réouvertures espacées de 2 s, compteur remis à
 *   zéro à chaque image revenue ; un film reprend à la dernière position ;
 * - un direct qui « se termine » est une coupure ; un film qui se termine à plus de 30 s de sa durée aussi.
 */
class PlaybackRecovery(private val isVod: Boolean, private val canTryOtherFormat: Boolean) {
    var everPlayed = false
        private set
    private var reconnections = 0
    private var triedOtherFormat = false

    fun onFirstFrame() {
        everPlayed = true
        reconnections = 0
    }

    /** « Relancer le flux » : nouveaux essais, sans oublier qu'une image a déjà été affichée. */
    fun restart() {
        reconnections = 0
        triedOtherFormat = false
    }

    fun onError(): RecoveryAction = when {
        everPlayed && reconnections < MAX_RECONNECTIONS -> {
            reconnections++
            RecoveryAction.Reconnect(keepPosition = isVod)
        }
        !isVod && !everPlayed && canTryOtherFormat && !triedOtherFormat -> {
            triedOtherFormat = true
            RecoveryAction.OtherFormat
        }
        else -> RecoveryAction.GiveUp
    }

    fun onEnded(positionMs: Long, durationMs: Long): RecoveryAction {
        if (!isVod) return onError()
        val premature = durationMs > 0 && positionMs < durationMs - PREMATURE_END_MARGIN_MS
        return if (premature && everPlayed && reconnections < MAX_RECONNECTIONS) onError() else RecoveryAction.Finished
    }

    companion object {
        const val MAX_RECONNECTIONS = 3
        const val RECONNECT_DELAY_MS = 2_000L
        /** Une « fin » à plus de 30 s de la durée annoncée est traitée comme une coupure. */
        const val PREMATURE_END_MARGIN_MS = 30_000L
    }
}
