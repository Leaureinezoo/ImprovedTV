package app.improvedtv.core.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Révision du 15/12 : contrôle parental, code redemandé au retour dans l'app après plus d'1 minute. */
class ParentalLockTest {
    private var now = 0L
    private val lock = ParentalLock { now }

    /** Review Focus 3. */
    @Test
    fun parentalPlaylistLocksAfterOneMinuteInBackground() {
        lock.unlock(7)
        lock.onAppBackground()
        now += 59_000
        lock.onAppForeground()
        assertTrue(lock.isUnlocked(7))
        lock.onAppBackground()
        now += 61_000
        lock.onAppForeground()
        assertFalse(lock.isUnlocked(7))
    }

    @Test
    fun openingFromPlaylistsLocksAgain() {
        lock.unlock(7)
        lock.lock(7)
        assertFalse(lock.isUnlocked(7))
    }
}
