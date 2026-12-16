package app.improvedtv.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DisplayModeSelectorTest {
    private val m60 = DisplayModeInfo(1, 3840, 2160, 60f)
    private val m50 = DisplayModeInfo(2, 3840, 2160, 50f)
    private val m24 = DisplayModeInfo(3, 3840, 2160, 24f)
    private val m2398 = DisplayModeInfo(4, 3840, 2160, 23.976f)
    private val m5994 = DisplayModeInfo(5, 3840, 2160, 59.94f)
    private val hd50 = DisplayModeInfo(6, 1920, 1080, 50f)

    private fun choose(modes: List<DisplayModeInfo>, current: DisplayModeInfo, fps: Float) =
        DisplayModeSelector.choose(modes, current, fps)

    @Test fun fps25PicksFifty() = assertEquals(m50, choose(listOf(m60, m50, m24, hd50), m60, 25f))
    @Test fun fps50PicksFifty() = assertEquals(m50, choose(listOf(m60, m50), m60, 50f))
    @Test fun exactFilmRatePreferred() = assertEquals(m2398, choose(listOf(m60, m24, m2398), m60, 23.976f))
    @Test fun filmFallsBackToTwentyFour() = assertEquals(m24, choose(listOf(m60, m24), m60, 23.976f))
    @Test fun alreadyMatchingMeansNoSwitch() = assertNull(choose(listOf(m60, m5994), m5994, 29.97f))
    @Test fun noSuitableModeMeansNoSwitch() = assertNull(choose(listOf(m60), m60, 25f))
    @Test fun unknownFpsMeansNoSwitch() = assertNull(choose(listOf(m60, m50), m60, -1f))
    @Test fun neverChangesResolution() = assertNull(choose(listOf(m60, hd50), m60, 50f))

    @Test fun currentFiftyKeptForTwentyFiveEvenIfTwentyFiveExists() {
        val m25 = DisplayModeInfo(7, 3840, 2160, 25f)
        assertNull(choose(listOf(m25, m50, m60), m50, 25f))
    }
}
