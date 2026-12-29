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

    /** Mesuré le 29/12 : deux appareils sur un abonnement à une connexion s'éjectent toutes les 45 s environ. */
    @Test
    fun liveCutThreeTimesInThreeMinutesMeansTheSubscriptionIsUsedElsewhere() {
        var now = 0L
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = true, nowMs = { now })
        r.onFirstFrame()
        repeat(2) {
            now += 45_000
            assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onEnded(0, 0))
            r.onFirstFrame()
        }
        now += 45_000
        assertEquals(RecoveryAction.UsedElsewhere, r.onEnded(0, 0))
    }

    @Test
    fun rareLiveCutsKeepReconnecting() {
        var now = 0L
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = true, nowMs = { now })
        r.onFirstFrame()
        repeat(10) {
            now += 91_000
            assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onEnded(0, 0))
            r.onFirstFrame()
        }
    }

    @Test
    fun networkErrorsAreNotBlamedOnAnotherDevice() {
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = true, nowMs = { 0 })
        r.onFirstFrame()
        repeat(5) {
            assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onError())
            r.onFirstFrame()
        }
    }

    @Test
    fun resumingHereForgetsEarlierCuts() {
        val r = PlaybackRecovery(isVod = false, canTryOtherFormat = true, nowMs = { 0 })
        r.onFirstFrame()
        repeat(3) { r.onEnded(0, 0); r.onFirstFrame() }
        r.restart()
        assertEquals(RecoveryAction.Reconnect(keepPosition = false), r.onEnded(0, 0))
    }
}
