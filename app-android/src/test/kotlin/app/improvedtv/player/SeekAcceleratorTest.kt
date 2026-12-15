package app.improvedtv.player

import kotlin.test.Test
import kotlin.test.assertEquals

/** Spec 1c : gauche / droite = ±10 s, plus vite si l'on maintient la touche. */
class SeekAcceleratorTest {
    @Test fun stepsGrowWhileKeyIsHeld() {
        assertEquals(10_000L, SeekAccelerator.stepMs(0))
        assertEquals(10_000L, SeekAccelerator.stepMs(2))
        assertEquals(30_000L, SeekAccelerator.stepMs(3))
        assertEquals(30_000L, SeekAccelerator.stepMs(7))
        assertEquals(60_000L, SeekAccelerator.stepMs(8))
    }
}
