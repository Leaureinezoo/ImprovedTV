package app.improvedtv.core.player

import kotlin.time.TimeSource

/** Ce que le lecteur doit faire après une erreur ou une fin de flux. */
sealed interface RecoveryAction {
    /** Rouvrir le même flux après [PlaybackRecovery.RECONNECT_DELAY_MS] ; [keepPosition] : à la dernière position (film). */
    data class Reconnect(val keepPosition: Boolean) : RecoveryAction

    /** Direct qui n'a jamais démarré : un essai dans l'autre format (TS ↔ M3U8). */
    data object OtherFormat : RecoveryAction

    /**
     * Direct fermé par le serveur [PlaybackRecovery.MAX_CLOSE_CUTS] fois en peu de temps : l'abonnement est sans doute
     * utilisé sur un autre appareil. Ne plus rouvrir (chacun éjecterait l'autre sans fin) ; l'utilisateur reprend s'il veut.
     */
    data object UsedElsewhere : RecoveryAction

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
 * - un direct qui « se termine » est une coupure, rouverte de même ; à la troisième en 3 min, on s'arrête
 *   ([RecoveryAction.UsedElsewhere]). Mesuré le 29/12 : sur un abonnement à une connexion, deux appareils s'éjectent
 *   toutes les 45 s environ, sans qu'aucun n'atteigne la limite de réouvertures, puisque l'image revient à chaque fois.
 *   Le compteur de connexions du fournisseur ne peut pas trancher : il a 10 s (TS) à plus d'une minute (M3U8) de retard ;
 * - un film qui se termine à plus de 30 s de sa durée est aussi une coupure.
 */
class PlaybackRecovery(
    private val isVod: Boolean,
    private val canTryOtherFormat: Boolean,
    private val nowMs: () -> Long,
) {
    /** Horloge du système (Swift ne voit pas les valeurs par défaut de Kotlin). */
    constructor(isVod: Boolean, canTryOtherFormat: Boolean) : this(isVod, canTryOtherFormat, monotonicClock())

    var everPlayed = false
        private set
    private var reconnections = 0
    private var triedOtherFormat = false
    /** Instants des dernières fermetures du direct par le serveur. */
    private val serverCuts = ArrayDeque<Long>()

    fun onFirstFrame() {
        everPlayed = true
        reconnections = 0
    }

    /** « Relancer le flux » : nouveaux essais, sans oublier qu'une image a déjà été affichée. */
    fun restart() {
        reconnections = 0
        triedOtherFormat = false
        serverCuts.clear()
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
        if (!isVod) return onLiveClosed()
        val premature = durationMs > 0 && positionMs < durationMs - PREMATURE_END_MARGIN_MS
        return if (premature && everPlayed && reconnections < MAX_RECONNECTIONS) onError() else RecoveryAction.Finished
    }

    private fun onLiveClosed(): RecoveryAction {
        if (everPlayed) {
            val now = nowMs()
            serverCuts.addLast(now)
            while (now - serverCuts.first() > CLOSE_CUTS_WINDOW_MS) serverCuts.removeFirst()
            if (serverCuts.size >= MAX_CLOSE_CUTS) return RecoveryAction.UsedElsewhere
        }
        return onError()
    }

    companion object {
        const val MAX_CLOSE_CUTS = 3
        const val CLOSE_CUTS_WINDOW_MS = 180_000L
        const val MAX_RECONNECTIONS = 3
        const val RECONNECT_DELAY_MS = 2_000L
        /** Une « fin » à plus de 30 s de la durée annoncée est traitée comme une coupure. */
        const val PREMATURE_END_MARGIN_MS = 30_000L
    }
}

private fun monotonicClock(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}
