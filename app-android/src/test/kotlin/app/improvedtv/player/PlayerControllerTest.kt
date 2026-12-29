package app.improvedtv.player

import app.improvedtv.core.player.ViewMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerControllerTest {
    private val scope = TestScope(StandardTestDispatcher())
    private val engine = FakeEngine()
    private val controller = PlayerController(scope.backgroundScope, engineFactory = { engine })
    private val tf1 = NowPlaying(10, "TF1", "http://d.tld/live/moi/secret/10.ts")

    @Test
    fun previewThenFullscreenUsesOneStream() {
        controller.play(tf1)
        controller.attach(null, ViewMode.PREVIEW)
        controller.attach(null, ViewMode.FULLSCREEN)
        controller.play(tf1) // même chaîne : rien n'est rouvert
        assertEquals(1, engine.loads.size)
        assertEquals(ViewMode.FULLSCREEN, controller.viewMode.value)
    }

    @Test
    fun otherChannelReplacesStream() {
        controller.play(tf1)
        controller.play(NowPlaying(12, "France 2", "http://d.tld/live/moi/secret/12.ts"))
        assertEquals(listOf(tf1.url, "http://d.tld/live/moi/secret/12.ts"), engine.loads)
        assertEquals(12L, controller.nowPlaying.value?.itemId)
    }

    @Test
    fun tsFailureRetriesOnceInM3u8() {
        controller.play(tf1)
        engine.fail()
        engine.fail()
        assertEquals(listOf(tf1.url, "http://d.tld/live/moi/secret/10.m3u8"), engine.loads)
        assertEquals("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", controller.error.value)
    }

    @Test
    fun droppedStreamReconnectsThreeTimesThenShowsError() = scope.runTest {
        controller.play(tf1)
        engine.firstFrame()
        repeat(3) {
            engine.fail()
            advanceTimeBy(1_999); runCurrent()
            assertEquals(it + 1, engine.loads.size) // pas avant 2 s
            advanceTimeBy(1); runCurrent()
            assertEquals(it + 2, engine.loads.size)
        }
        engine.fail()
        advanceTimeBy(10_000); runCurrent()
        assertEquals(4, engine.loads.size)
        assertEquals("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", controller.error.value)
    }

    @Test
    fun reconnectionCounterResetsOnceFramesFlowAgain() = scope.runTest {
        controller.play(tf1)
        engine.firstFrame()
        repeat(5) {
            engine.fail()
            advanceTimeBy(2_000); runCurrent()
            engine.firstFrame()
        }
        assertEquals(6, engine.loads.size)
        assertNull(controller.error.value)
    }

    @Test
    fun backgroundStopsAudioAndForegroundReopens() {
        controller.play(tf1)
        controller.onAppBackground()
        assertEquals(1, engine.stops)
        controller.onAppForeground()
        assertEquals(listOf(tf1.url, tf1.url), engine.loads)
    }

    @Test
    fun foregroundWithoutPlaybackOpensNothing() {
        controller.onAppBackground()
        controller.onAppForeground()
        assertEquals(emptyList(), engine.loads)
    }

    @Test
    fun audioUnsupportedReported() {
        controller.play(tf1)
        engine.listener!!.onAudioSupport(hasAudio = true, anySupported = false)
        assertEquals(PlayerController.AUDIO_UNSUPPORTED, controller.error.value)
    }

    @Test
    fun stopForgetsChannel() {
        controller.play(tf1)
        controller.stop()
        assertNull(controller.nowPlaying.value)
        controller.play(tf1)
        assertEquals(2, engine.loads.size)
    }

    @Test
    fun trackChoiceGoesToEngine() {
        controller.play(tf1)
        controller.selectTrack(TrackKind.AUDIO, "1:0")
        controller.selectTrack(TrackKind.TEXT, null)
        assertEquals(listOf(TrackKind.AUDIO to "1:0", TrackKind.TEXT to null), engine.selections)
    }

    /** Revue finale M3 : une lecture demandée juste après le passage en arrière-plan n'ouvre rien avant le retour. */
    @Test
    fun playWhileInBackgroundWaitsForForeground() {
        controller.onAppBackground()
        controller.play(tf1)
        assertEquals(emptyList(), engine.loads)
        controller.onAppForeground()
        assertEquals(listOf(tf1.url), engine.loads)
    }

    // ---------- films et épisodes (phase 1c-2) ----------
    private val movie = NowPlaying(21, "Intouchables", "http://d.tld/movie/moi/secret/21.mp4", kind = PlayKind.MOVIE, startPositionMs = 42_000)

    @Test
    fun movieStartsAtResumePosition() {
        controller.play(movie)
        assertEquals(listOf(movie.url), engine.loads)
        assertEquals(listOf(42_000L), engine.seeks)
    }

    @Test
    fun vodErrorReopensAtSamePosition() = scope.runTest {
        controller.play(movie)
        engine.firstFrame()
        engine.position = 600_000
        engine.fail()
        advanceTimeBy(2_000); runCurrent()
        assertEquals(listOf(movie.url, movie.url), engine.loads)
        assertEquals(600_000L, engine.seeks.last())
        assertTrue(engine.loads.none { it.endsWith(".m3u8") })
    }

    /** Relecture finale : un serveur qui ferme la connexion peut ressembler à une fin ; le film doit reprendre là. */
    @Test
    fun prematureEndReopensAtPosition() = scope.runTest {
        val ended = mutableListOf<NowPlaying>()
        val saved = mutableListOf<Pair<Long, Long>>()
        controller.progressSink = ProgressSink { _, position, duration -> saved += position to duration }
        backgroundScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { controller.ended.collect { ended += it } }
        controller.play(movie)
        engine.firstFrame()
        engine.position = 2_400_000 // 40 min sur 1 h 40
        engine.listener!!.onEnded()
        advanceTimeBy(2_000); runCurrent()
        assertTrue(ended.isEmpty())
        assertEquals(listOf(movie.url, movie.url), engine.loads)
        assertEquals(2_400_000L, engine.seeks.last())
        assertTrue(saved.none { it.first == it.second }, "film enregistré comme fini : $saved")
    }

    @Test
    fun endWithUnknownDurationKeepsResumePoint() = scope.runTest {
        val saved = mutableListOf<Pair<Long, Long>>()
        controller.progressSink = ProgressSink { _, position, duration -> saved += position to duration }
        controller.play(movie)
        engine.firstFrame()
        engine.duration = 0
        engine.position = 0
        engine.listener!!.onEnded()
        runCurrent()
        assertTrue(saved.isEmpty(), "reprise effacée : $saved")
    }

    /** Relecture finale : un film en pause ne repart pas tout seul au retour dans l'app (« aucune vidéo sans action »). */
    @Test
    fun foregroundKeepsPausedMovie() {
        controller.play(movie)
        engine.firstFrame()
        engine.playing.value = true
        controller.togglePause()
        engine.position = 600_000
        controller.onAppBackground()
        controller.onAppForeground()
        assertEquals(2, engine.loads.size)
        assertEquals(600_000L, engine.seeks.last())
        assertTrue(engine.paused, "le film a repris tout seul")
    }

    @Test
    fun endOfMovieIsNotAnError() = scope.runTest {
        val ended = mutableListOf<NowPlaying>()
        backgroundScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { controller.ended.collect { ended += it } }
        controller.play(movie)
        engine.firstFrame()
        engine.position = engine.duration // une vraie fin arrive à la durée du titre
        engine.listener!!.onEnded()
        advanceTimeBy(10_000); runCurrent()
        assertEquals(listOf(movie), ended)
        assertNull(controller.error.value)
        assertEquals(1, engine.loads.size)
    }

    @Test
    fun liveEndStillReconnects() = scope.runTest {
        controller.play(tf1)
        engine.firstFrame()
        engine.listener!!.onEnded()
        advanceTimeBy(2_000); runCurrent()
        assertEquals(2, engine.loads.size)
    }

    /** Trois coupures rapprochées : l'autre appareil n'est plus éjecté ; l'utilisateur reprend ici s'il le veut. */
    @Test
    fun subscriptionUsedElsewhereStopsReconnectingUntilAsked() = scope.runTest {
        controller.play(tf1)
        repeat(3) {
            engine.firstFrame()
            engine.listener!!.onEnded()
            advanceTimeBy(2_000); runCurrent()
        }
        advanceTimeBy(60_000); runCurrent()
        assertEquals(3, engine.loads.size)
        assertEquals(PlayerController.USED_ELSEWHERE, controller.error.value)

        controller.play(tf1) // la même chaîne, choisie à nouveau
        assertEquals(4, engine.loads.size)
        assertNull(controller.error.value)
    }

    @Test
    fun seekByMovesAndClampsToZero() {
        controller.play(movie)
        engine.position = 5_000
        controller.seekBy(-10_000)
        assertEquals(0L, engine.seeks.last())
        engine.position = 50_000
        controller.seekBy(10_000)
        assertEquals(60_000L, engine.seeks.last())
    }

    @Test
    fun togglePauseFollowsEngine() {
        controller.play(movie)
        engine.playing.value = true
        controller.togglePause()
        assertTrue(engine.paused)
    }

    @Test
    fun foregroundReopensMovieWhereItWas() {
        controller.play(movie)
        engine.firstFrame()
        engine.position = 300_000
        controller.onAppBackground()
        controller.onAppForeground()
        assertEquals(300_000L, engine.seeks.last())
    }
}
