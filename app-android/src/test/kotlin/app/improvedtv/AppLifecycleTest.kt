package app.improvedtv

import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.player.NowPlaying
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Relecture finale : premier plan / arrière-plan avec le contrôle parental. */
class AppLifecycleTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp()
    private val c = app.container
    private val tf1 = NowPlaying(10, "TF1", "http://d.tld/live/moi/secret/10.ts")

    private suspend fun parentalPlaying(): Long {
        val p = app.loadedPlaylist()
        c.protection.protect(p, ProtectionLevel.PARENTAL, "1234")
        c.reloadPlaylists()
        c.parentalLock.unlock(p)
        c.player.play(tf1)
        return p
    }

    /** C1 : reverrouillée au retour, la chaîne ne repart pas derrière l'écran du code (pas de son). */
    @Test
    fun relockedParentalPlaylistDoesNotResumeItsChannel() = runTest {
        val p = parentalPlaying()
        c.onAppBackground(finishing = false)
        app.elapsedMs += 61_000
        val loads = app.engine.loads.size
        c.onAppForeground()
        assertFalse(c.parentalLock.isUnlocked(p))
        assertEquals(loads, app.engine.loads.size)
        assertNull(c.player.nowPlaying.value)
    }

    @Test
    fun shortBackgroundResumesTheChannel() = runTest {
        val p = parentalPlaying()
        c.onAppBackground(finishing = false)
        app.elapsedMs += 30_000
        val loads = app.engine.loads.size
        c.onAppForeground()
        assertTrue(c.parentalLock.isUnlocked(p))
        assertEquals(loads + 1, app.engine.loads.size)
    }

    /** M13 : sortie de l'app par le retour (Android 8 à 11 : l'activité se termine) → code redemandé, même tout de suite. */
    @Test
    fun leavingByBackLocksAtOnce() = runTest {
        val p = parentalPlaying()
        c.onAppBackground(finishing = true)
        c.onAppForeground()
        assertFalse(c.parentalLock.isUnlocked(p))
    }

    /** M5 : le reverrouillage suit l'horloge monotone, pas l'heure du système (qui peut reculer). */
    @Test
    fun relockUsesMonotonicClock() = runTest {
        val p = parentalPlaying()
        c.onAppBackground(finishing = false)
        app.now -= 3_600 // l'heure recule d'une heure : sans effet
        app.elapsedMs += 10_000
        c.onAppForeground()
        assertTrue(c.parentalLock.isUnlocked(p))
    }
}
