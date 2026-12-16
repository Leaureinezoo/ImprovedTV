package app.improvedtv.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Spec 1c : jamais de bascule pendant l'aperçu, bascule au plein écran, conservée au retour à la liste. */
class FrameRatePolicyTest {
    private val m60 = DisplayModeInfo(1, 3840, 2160, 60f)
    private val m50 = DisplayModeInfo(2, 3840, 2160, 50f)
    private val modes = listOf(m60, m50)

    @Test fun neverSwitchesInPreview() = assertNull(FrameRatePolicy.target(ViewMode.PREVIEW, true, 25f, m60, modes, m60))
    @Test fun switchesInFullscreen() = assertEquals(m50, FrameRatePolicy.target(ViewMode.FULLSCREEN, true, 25f, m60, modes, m60))
    @Test fun keepsModeBackInPreview() = assertNull(FrameRatePolicy.target(ViewMode.PREVIEW, true, 30f, m50, modes, m60))
    @Test fun disabledRestoresOriginal() = assertEquals(m60, FrameRatePolicy.target(ViewMode.FULLSCREEN, false, 25f, m50, modes, m60))
    @Test fun unknownRateKeepsMode() = assertNull(FrameRatePolicy.target(ViewMode.FULLSCREEN, true, null, m50, modes, m60))
    @Test fun alreadyMatchingKeepsMode() = assertNull(FrameRatePolicy.target(ViewMode.FULLSCREEN, true, 50f, m50, modes, m60))
}
