package app.improvedtv.feature.live.tv

import android.view.KeyEvent

/** Touches de la télécommande utiles à l'app. */
enum class TvKey { UP, DOWN, LEFT, RIGHT, CENTER, BACK, MENU;

    companion object {
        fun of(keyCode: Int): TvKey? = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> UP
            KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> CENTER
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> BACK
            KeyEvent.KEYCODE_MENU -> MENU
            else -> null
        }
    }
}

/** Colonne (ou partie de la fiche) qui a le focus. */
enum class TvFocus { CATEGORIES, CHANNELS, SHEET_VIDEO, SHEET_BUTTONS }

/** [highlighted] : chaîne surlignée dans la liste ; [previewing] : chaîne dont l'aperçu tourne dans la fiche. */
data class LiveTvState(
    val focus: TvFocus,
    val highlighted: Long?,
    val previewing: Long?,
    val previewEnabled: Boolean = true,
)

sealed interface TvAction {
    data class StartPreview(val itemId: Long) : TvAction
    data class OpenFullscreen(val itemId: Long) : TvAction
    data object None : TvAction
}

/** [handled] faux : la touche est laissée à Compose (déplacement dans une liste, bouton de la fiche, sortie de l'app). */
data class LiveTvTransition(val state: LiveTvState, val action: TvAction = TvAction.None, val handled: Boolean = true)

/**
 * Direct sur télé, trois colonnes (spec 1c) : naviguer ne lance jamais de vidéo ; premier OK sur une chaîne = aperçu
 * dans la fiche et focus sur la vidéo ; OK sur la vidéo = plein écran ; bas = boutons de la fiche ; retour ou gauche
 * depuis la fiche = la liste, l'aperçu continue. Aperçu désactivé dans les réglages : OK = plein écran directement.
 */
object LiveTvKeys {
    fun reduce(state: LiveTvState, key: TvKey): LiveTvTransition {
        val unhandled = LiveTvTransition(state, handled = false)
        return when (state.focus) {
            TvFocus.CATEGORIES -> when (key) {
                TvKey.RIGHT, TvKey.CENTER -> LiveTvTransition(state.copy(focus = TvFocus.CHANNELS))
                else -> unhandled
            }
            TvFocus.CHANNELS -> when (key) {
                TvKey.CENTER -> okOnChannel(state)
                TvKey.LEFT, TvKey.BACK -> LiveTvTransition(state.copy(focus = TvFocus.CATEGORIES))
                TvKey.RIGHT -> LiveTvTransition(state.copy(focus = if (state.previewing != null) TvFocus.SHEET_VIDEO else TvFocus.SHEET_BUTTONS))
                else -> unhandled
            }
            TvFocus.SHEET_VIDEO -> when (key) {
                TvKey.CENTER -> state.previewing?.let { LiveTvTransition(state, TvAction.OpenFullscreen(it)) } ?: unhandled
                TvKey.DOWN -> LiveTvTransition(state.copy(focus = TvFocus.SHEET_BUTTONS))
                TvKey.LEFT, TvKey.BACK -> LiveTvTransition(state.copy(focus = TvFocus.CHANNELS))
                else -> LiveTvTransition(state)
            }
            TvFocus.SHEET_BUTTONS -> when (key) {
                TvKey.UP -> if (state.previewing != null) LiveTvTransition(state.copy(focus = TvFocus.SHEET_VIDEO)) else LiveTvTransition(state)
                TvKey.BACK -> LiveTvTransition(state.copy(focus = TvFocus.CHANNELS))
                TvKey.LEFT -> unhandled // d'un bouton à l'autre ; depuis le premier, Compose revient à la liste
                else -> unhandled
            }
        }
    }

    private fun okOnChannel(state: LiveTvState): LiveTvTransition {
        val channel = state.highlighted ?: return LiveTvTransition(state, handled = false)
        if (!state.previewEnabled) return LiveTvTransition(state.copy(previewing = channel), TvAction.OpenFullscreen(channel))
        if (state.previewing == channel) return LiveTvTransition(state.copy(focus = TvFocus.SHEET_VIDEO))
        return LiveTvTransition(state.copy(focus = TvFocus.SHEET_VIDEO, previewing = channel), TvAction.StartPreview(channel))
    }
}
