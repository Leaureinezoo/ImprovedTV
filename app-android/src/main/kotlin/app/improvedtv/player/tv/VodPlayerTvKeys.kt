package app.improvedtv.player.tv

import app.improvedtv.feature.live.tv.TvKey
import app.improvedtv.player.SeekAccelerator

/**
 * Ce qui est affiché par-dessus un film ou un épisode en plein écran : rien ; la barre de progression seule (les
 * touches avancent, reculent, mettent en pause) ; les icônes (les touches s'y déplacent) ; un panneau.
 */
enum class VodOverlay { NONE, PROGRESS, CONTROLS, OPTIONS }

sealed interface VodAction {
    data object TogglePause : VodAction
    data class SeekBy(val deltaMs: Long) : VodAction

    /** Retour à la liste (la position est enregistrée par le lecteur). */
    data object Close : VodAction
    data object None : VodAction
}

/** [handled] faux : la touche est laissée aux commandes ou au panneau ouvert. */
data class VodTransition(val overlay: VodOverlay, val action: VodAction = VodAction.None, val handled: Boolean = true)

/**
 * Films et séries sur télé : OK = lecture / pause ; gauche / droite = −10 s / +10 s, plus vite si l'on maintient la
 * touche ([SeekAccelerator]), y compris quand la barre de progression est affichée ; haut ou Menu = icônes, bas = barre
 * seule (comme le direct et l'Apple TV, retour du 20/12) ; retour ferme ce qui est ouvert, sinon quitte.
 */
object VodPlayerTvKeys {
    fun reduce(overlay: VodOverlay, key: TvKey, repeatCount: Int): VodTransition = when (overlay) {
        VodOverlay.NONE, VodOverlay.PROGRESS -> when (key) {
            TvKey.CENTER -> VodTransition(VodOverlay.PROGRESS, VodAction.TogglePause)
            TvKey.LEFT -> VodTransition(VodOverlay.PROGRESS, VodAction.SeekBy(-SeekAccelerator.stepMs(repeatCount)))
            TvKey.RIGHT -> VodTransition(VodOverlay.PROGRESS, VodAction.SeekBy(SeekAccelerator.stepMs(repeatCount)))
            TvKey.UP, TvKey.MENU -> VodTransition(VodOverlay.CONTROLS)
            TvKey.DOWN -> VodTransition(VodOverlay.PROGRESS)
            TvKey.BACK -> if (overlay == VodOverlay.NONE) VodTransition(VodOverlay.NONE, VodAction.Close) else VodTransition(VodOverlay.NONE)
        }
        VodOverlay.CONTROLS -> when (key) {
            TvKey.BACK, TvKey.MENU -> VodTransition(VodOverlay.NONE)
            TvKey.DOWN -> VodTransition(VodOverlay.PROGRESS)
            else -> VodTransition(overlay, handled = false)
        }
        VodOverlay.OPTIONS -> when (key) {
            TvKey.BACK -> VodTransition(VodOverlay.CONTROLS)
            else -> VodTransition(overlay, handled = false)
        }
    }
}
