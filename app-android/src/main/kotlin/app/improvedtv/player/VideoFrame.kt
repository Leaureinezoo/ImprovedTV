package app.improvedtv.player

import kotlin.math.roundToInt

/** Options > Format d'image. */
enum class AspectMode(val label: String) {
    FIT("Ajusté"),
    FILL("Remplir"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3"),
}

object VideoFrame {
    /**
     * Taille de la surface vidéo, centrée dans un écran [width] x [height] : toute l'image (Ajusté), l'écran couvert
     * quitte à rogner (Remplir), ou une proportion imposée. Sans proportion connue, la surface occupe l'écran.
     */
    fun size(width: Int, height: Int, videoAspect: Float?, mode: AspectMode): Pair<Int, Int> {
        val aspect = when (mode) {
            AspectMode.RATIO_16_9 -> 16f / 9f
            AspectMode.RATIO_4_3 -> 4f / 3f
            else -> videoAspect?.takeIf { it > 0f } ?: return width to height
        }
        val screenAspect = width.toFloat() / height
        val fitWidth = aspect <= screenAspect
        val byHeight = if (mode == AspectMode.FILL) !fitWidth else fitWidth
        return if (byHeight) (height * aspect).roundToInt() to height else width to (width / aspect).roundToInt()
    }
}
