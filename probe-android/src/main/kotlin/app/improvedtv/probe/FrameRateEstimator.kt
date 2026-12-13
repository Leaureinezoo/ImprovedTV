package app.improvedtv.probe

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Mesure la cadence réelle d'une vidéo à partir des horodatages des images décodées.
 * Nécessaire pour le direct en TS : ExoPlayer n'y connaît pas la cadence (Format.frameRate inconnu),
 * ce qui empêche le calage de cadence.
 */
class FrameRateEstimator(private val window: Int = 120, private val minSamples: Int = 30) {
    private val deltas = ArrayDeque<Long>()
    private var lastUs: Long? = null

    @Synchronized
    fun onFrame(presentationTimeUs: Long) {
        val previous = lastUs
        lastUs = presentationTimeUs
        if (previous == null) return
        val delta = presentationTimeUs - previous
        if (delta !in MIN_DELTA_US..MAX_DELTA_US) return // doublon, retour arrière ou saut de segment
        deltas.addLast(delta)
        if (deltas.size > window) deltas.removeFirst()
    }

    /** Cadence en images/s, ramenée aux cadences standard (23,976, 25, 50…), ou null si pas assez d'images. */
    @Synchronized
    fun estimate(): Float? {
        if (deltas.size < minSamples) return null
        val median = deltas.sorted()[deltas.size / 2]
        val fps = 1_000_000.0 / median
        STANDARD_RATES.firstOrNull { abs(fps - it) / it <= SNAP_TOLERANCE }?.let { return it.toFloat() }
        return ((fps * 1000).roundToInt() / 1000.0).toFloat()
    }

    @Synchronized
    fun reset() {
        deltas.clear()
        lastUs = null
    }

    private companion object {
        const val MIN_DELTA_US = 1_000L    // 1000 im/s
        const val MAX_DELTA_US = 200_000L  // 5 im/s
        const val SNAP_TOLERANCE = 0.005
        val STANDARD_RATES = listOf(23.976, 24.0, 25.0, 29.97, 30.0, 47.952, 48.0, 50.0, 59.94, 60.0, 100.0, 119.88, 120.0)
    }
}
