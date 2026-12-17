package app.improvedtv.core.player

import kotlin.test.Test
import kotlin.test.assertEquals

/** Règles de reprise après une coupure, partagées par Android et l'Apple TV. */
class PlaybackRecoveryTest {
    @Test
    fun liveThatNeverStartedTriesTheOtherFormatOnce() {
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = true)
        assertEquals(RecoveryAction.OtherFormat, r.onError())
        assertEquals(RecoveryAction.GiveUp, r.onError())
    }

    @Test
    fun liveWithoutOtherFormatGivesUpIfItNeverStarted() {
        assertEquals(RecoveryAction.GiveUp, PlaybackRecovery(isVod = false, canTryOtherFormat = false).onError())
    }

    @Test
    fun liveCutAfterFirstImageReconnectsThreeTimes() {
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = true)
        r.onFirstFrame()
        repeat(3) { assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onError()) }
        assertEquals(RecoveryAction.GiveUp, r.onError())
    }

    @Test
    fun anImageAgainResetsTheCount() {
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = false)
        r.onFirstFrame()
        repeat(3) { r.onError() }
        r.onFirstFrame()
        assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onError())
    }

    @Test
    fun liveStreamEndingIsACut() {
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = false)
        r.onFirstFrame()
        assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onEnded(positionMs = 0, durationMs = 0))
    }

    @Test
    fun filmEndingFarFromItsEndReopensAtThePosition() {
        val r = PlaybackRecovery(isVod = true, canTryOtherFormat = false)
        r.onFirstFrame()
        assertEquals(RecoveryAction.Reconnect(keepPosition = true), r.onEnded(positionMs = 600_000, durationMs = 6_000_000))
        assertEquals(RecoveryAction.Finished, r.onEnded(positionMs = 5_990_000, durationMs = 6_000_000))
        assertEquals(RecoveryAction.Finished, PlaybackRecovery(isVod = true, canTryOtherFormat = false).onEnded(10, 0))
    }

    @Test
    fun filmErrorBeforeAnyImageIsShown() {
        assertEquals(RecoveryAction.GiveUp, PlaybackRecovery(isVod = true, canTryOtherFormat = true).onError())
    }

    @Test
    fun restartKeepsTheFirstImageButResetsTheCount() {
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = true)
        r.onFirstFrame()
        repeat(3) { r.onError() }
        r.restart()
        assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onError())
    }
}
