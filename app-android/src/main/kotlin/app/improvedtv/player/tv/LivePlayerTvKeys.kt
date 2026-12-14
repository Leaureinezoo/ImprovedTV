package app.improvedtv.player.tv

import app.improvedtv.feature.live.tv.TvKey

/** Ce qui est affiché par-dessus l'image en plein écran. */
enum class LiveOverlay { NONE, BANNER, CHANNEL_LIST, ACTIONS, OPTIONS }

sealed interface PlayerAction {
    data object ZapNext : PlayerAction
    data object ZapPrevious : PlayerAction

    /** Retour aux trois colonnes (l'aperçu continue). */
    data object Close : PlayerAction
    data object None : PlayerAction
}

/** [handled] faux : la touche est laissée à la surimpression ouverte (liste, icônes, options). */
data class LivePlayerTransition(val overlay: LiveOverlay, val action: PlayerAction = PlayerAction.None, val handled: Boolean = true)

/**
 * Plein écran du direct sur télé (spec 1c) : haut / bas = chaîne précédente / suivante avec un bandeau de 3 s ;
 * OK = liste des chaînes par-dessus l'image ; droite ou Menu = rangée d'icônes ; retour ferme ce qui est ouvert,
 * sinon revient aux trois colonnes.
 */
object LivePlayerTvKeys {
    fun reduce(overlay: LiveOverlay, key: TvKey): LivePlayerTransition = when (overlay) {
        LiveOverlay.NONE, LiveOverlay.BANNER -> when (key) {
            TvKey.UP -> LivePlayerTransition(LiveOverlay.BANNER, PlayerAction.ZapPrevious)
            TvKey.DOWN -> LivePlayerTransition(LiveOverlay.BANNER, PlayerAction.ZapNext)
            TvKey.CENTER -> LivePlayerTransition(LiveOverlay.CHANNEL_LIST)
            TvKey.RIGHT, TvKey.MENU -> LivePlayerTransition(LiveOverlay.ACTIONS)
            TvKey.BACK -> if (overlay == LiveOverlay.BANNER) LivePlayerTransition(LiveOverlay.NONE) else LivePlayerTransition(overlay, PlayerAction.Close)
            TvKey.LEFT -> LivePlayerTransition(overlay)
        }
        LiveOverlay.CHANNEL_LIST, LiveOverlay.ACTIONS -> when (key) {
            TvKey.BACK -> LivePlayerTransition(LiveOverlay.NONE)
            TvKey.MENU -> LivePlayerTransition(if (overlay == LiveOverlay.ACTIONS) LiveOverlay.NONE else LiveOverlay.ACTIONS)
            else -> LivePlayerTransition(overlay, handled = false)
        }
        LiveOverlay.OPTIONS -> when (key) {
            TvKey.BACK -> LivePlayerTransition(LiveOverlay.ACTIONS)
            else -> LivePlayerTransition(overlay, handled = false)
        }
    }
}
