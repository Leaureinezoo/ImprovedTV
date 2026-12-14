package app.improvedtv.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FrameRateEstimatorTest {
    private fun feed(estimator: FrameRateEstimator, startUs: Long, stepUs: Long, count: Int) {
        for (i in 0 until count) estimator.onFrame(startUs + i * stepUs)
    }

    @Test fun twentyFiveFps() {
        val e = FrameRateEstimator()
        feed(e, 0, 40_000, 60)
        assertEquals(25f, e.estimate())
    }

    @Test fun fiftyFps() {
        val e = FrameRateEstimator()
        feed(e, 1_000_000, 20_000, 60)
        assertEquals(50f, e.estimate())
    }

    @Test fun filmRateKeepsDecimals() {
        val e = FrameRateEstimator()
        feed(e, 0, 41_708, 60) // 23,976 im/s
        assertEquals(23.976f, e.estimate())
    }

    @Test fun notEnoughFramesGivesNull() {
        val e = FrameRateEstimator()
        feed(e, 0, 40_000, 10)
        assertNull(e.estimate())
    }

    @Test fun ignoresJumpsAndDuplicates() {
        val e = FrameRateEstimator()
        feed(e, 0, 40_000, 40)
        e.onFrame(40 * 40_000L)          // doublon
        e.onFrame(10_000_000)            // saut (changement de segment)
        feed(e, 10_040_000, 40_000, 40)
        assertEquals(25f, e.estimate())
    }

    @Test fun resetForgetsHistory() {
        val e = FrameRateEstimator()
        feed(e, 0, 40_000, 60)
        e.reset()
        assertNull(e.estimate())
    }

    /** Cas réel (MKV) : horodatages à la milliseconde, écarts alternant 41 et 42 ms pour du 23,976 im/s. */
    @Test fun millisecondTimestampsStillGiveFilmRate() {
        val e = FrameRateEstimator()
        for (i in 0 until 120) e.onFrame((i * 1_000_000.0 / 23.976 / 1000).toLong() * 1000)
        assertEquals(23.976f, e.estimate())
    }
}
