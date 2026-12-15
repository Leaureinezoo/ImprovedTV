package app.improvedtv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Reprises : position enregistrée toutes les 10 s, à la pause, à l'arrêt, en arrière-plan et à la fin. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProgressSaverTest {
    private val scope = TestScope(StandardTestDispatcher())
    private val engine = FakeEngine()
    private val player = PlayerController(scope.backgroundScope, engineFactory = { engine })
    private val saved = mutableListOf<Triple<Long, Long, Long>>() // id, position, durée
    private val finals = mutableListOf<Boolean>()
    private val movie = NowPlaying(21, "Intouchables", "http://d.tld/movie/moi/secret/21.mp4", kind = PlayKind.MOVIE)

    init {
        ProgressSaver(scope.backgroundScope, player, save = { item, position, duration, final ->
            saved += Triple(item.itemId, position, duration)
            finals += final
        })
    }

    @Test
    fun savesEveryTenSecondsWhilePlaying() = scope.runTest {
        player.play(movie)
        engine.firstFrame(); engine.playing.value = true
        engine.position = 12_000
        advanceTimeBy(25_000); runCurrent()
        assertEquals(2, saved.size)
    }

    @Test
    fun backgroundSavesPosition() = scope.runTest {
        player.play(movie)
        engine.firstFrame()
        engine.position = 300_000
        player.onAppBackground()
        runCurrent()
        assertEquals(Triple(21L, 300_000L, 6_000_000L), saved.last())
    }

    @Test
    fun pauseSaves() = scope.runTest {
        player.play(movie)
        engine.playing.value = true; runCurrent()
        engine.position = 70_000
        player.togglePause(); runCurrent()
        assertEquals(70_000L, saved.last().second)
    }

    @Test
    fun endSavesAsFinished() = scope.runTest {
        player.play(movie)
        engine.firstFrame()
        engine.position = engine.duration // une vraie fin arrive à la durée du titre
        engine.listener!!.onEnded(); runCurrent()
        assertEquals(Triple(21L, 6_000_000L, 6_000_000L), saved.last())
    }

    @Test
    fun liveIsNeverSaved() = scope.runTest {
        player.play(NowPlaying(10, "TF1", "http://d.tld/live/moi/secret/10.ts"))
        engine.firstFrame(); engine.playing.value = true
        advanceTimeBy(30_000); runCurrent()
        player.onAppBackground(); player.stop(); runCurrent()
        assertTrue(saved.isEmpty())
    }

    /** Relecture finale : l'enregistrement périodique ne fait pas relire les listes (box 2 Go) ; la pause, si. */
    @Test
    fun periodicSaveIsNotFinalButPauseIs() = scope.runTest {
        player.play(movie)
        engine.firstFrame(); engine.playing.value = true
        engine.position = 12_000
        advanceTimeBy(15_000); runCurrent()
        assertEquals(listOf(false), finals)
        player.togglePause(); runCurrent()
        assertEquals(listOf(false, true), finals)
    }
}
