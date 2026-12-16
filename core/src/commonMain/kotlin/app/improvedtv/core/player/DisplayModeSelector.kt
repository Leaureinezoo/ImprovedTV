package app.improvedtv.core.player

import kotlin.math.abs
import kotlin.math.roundToInt

data class DisplayModeInfo(val modeId: Int, val width: Int, val height: Int, val refreshRate: Float)

/**
 * Calage de la cadence d'affichage sur celle du contenu (ex. 50 Hz pour une chaîne française à 25 ou 50 images/s).
 * Ne change jamais la résolution, et ne bascule pas si le mode courant convient déjà (pas d'écran noir inutile).
 */
object DisplayModeSelector {
    private const val TOLERANCE = 0.0005f // 0,05 %
    private val MULTIPLES = 1..2

    /** Mode vers lequel basculer, ou null s'il ne faut pas basculer (déjà adapté, inconnu ou aucun mode convenable). */
    fun choose(modes: List<DisplayModeInfo>, current: DisplayModeInfo, contentFps: Float): DisplayModeInfo? {
        if (contentFps <= 0f) return null
        val candidates = modes.filter { it.width == current.width && it.height == current.height }

        // D'abord la correspondance exacte, puis le repli sur la cadence arrondie (24 Hz pour 23,976…).
        for (target in listOf(contentFps, contentFps.roundToInt().toFloat())) {
            if (MULTIPLES.any { fits(current.refreshRate, target, it) }) return null
            for (multiple in MULTIPLES) {
                candidates.firstOrNull { fits(it.refreshRate, target, multiple) }?.let { return it }
            }
        }
        return null
    }

    private fun fits(refreshRate: Float, fps: Float, multiple: Int): Boolean =
        abs(refreshRate / fps - multiple) <= multiple * TOLERANCE
}
