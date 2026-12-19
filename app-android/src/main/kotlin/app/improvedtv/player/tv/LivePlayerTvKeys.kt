package app.improvedtv.player.tv

import app.improvedtv.feature.live.tv.TvKey

/**
 * Ce qui est affiché par-dessus l'image en plein écran : [BANNER] le bandeau (noms du programme en cours et suivant),
 * [DETAILS] le bandeau avec leur résumé, [ACTIONS] la rangée d'icônes, [OPTIONS] un panneau (pistes, options).
 */
enum class LiveOverlay { NONE, BANNER, DETAILS, ACTIONS, OPTIONS }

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
 * Plein écran du direct sur télé, mêmes commandes que l'Apple TV (retours du 18/12) : gauche / droite = chaîne
 * précédente / suivante avec le bandeau ; OK = noms du programme, OK de nouveau = leur résumé, puis OK masque ;
 * haut ou Menu = rangée d'icônes ; bas masque le bandeau ; retour ferme ce qui est ouvert, sinon revient aux trois
 * colonnes.
 */
object LivePlayerTvKeys {
    fun reduce(overlay: LiveOverlay, key: TvKey): LivePlayerTransition = when (overlay) {
        LiveOverlay.NONE, LiveOverlay.BANNER, LiveOverlay.DETAILS -> when (key) {
            TvKey.LEFT -> LivePlayerTransition(LiveOverlay.BANNER, PlayerAction.ZapPrevious)
            TvKey.RIGHT -> LivePlayerTransition(LiveOverlay.BANNER, PlayerAction.ZapNext)
            TvKey.CENTER -> LivePlayerTransition(
                when (overlay) {
                    LiveOverlay.NONE -> LiveOverlay.BANNER
                    LiveOverlay.BANNER -> LiveOverlay.DETAILS
                    else -> LiveOverlay.NONE
                },
            )
            TvKey.UP, TvKey.MENU -> LivePlayerTransition(LiveOverlay.ACTIONS)
            TvKey.DOWN -> LivePlayerTransition(LiveOverlay.NONE)
            TvKey.BACK -> if (overlay == LiveOverlay.NONE) LivePlayerTransition(overlay, PlayerAction.Close) else LivePlayerTransition(LiveOverlay.NONE)
        }
        LiveOverlay.ACTIONS -> when (key) {
            TvKey.BACK, TvKey.MENU -> LivePlayerTransition(LiveOverlay.NONE)
            else -> LivePlayerTransition(overlay, handled = false)
        }
        LiveOverlay.OPTIONS -> when (key) {
            TvKey.BACK -> LivePlayerTransition(LiveOverlay.ACTIONS)
            else -> LivePlayerTransition(overlay, handled = false)
        }
    }
}
