package app.improvedtv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Moteur simulé : compte les ouvertures de flux et laisse le test déclencher image, erreur, pistes audio. */
private class FakeEngine : PlaybackEngine {
    val loads = mutableListOf<String>()
    var stops = 0
    var paused = false
    override var listener: PlaybackEngine.Listener? = null
    override fun load(url: String) { loads += url; paused = false }
    override fun play() { paused = false }
    override fun pause() { paused = true }
    override fun stop() { stops++ }
    override fun attach(surface: android.view.SurfaceView?) {}
    override fun detach(surface: android.view.SurfaceView?) {}
    override fun estimatedFps(): Float? = null
    override val techInfo = kotlinx.coroutines.flow.MutableStateFlow(TechInfo())
    override val videoAspect = kotlinx.coroutines.flow.MutableStateFlow<Float?>(null)
    override val tracks = kotlinx.coroutines.flow.MutableStateFlow<Map<TrackKind, List<TrackOption>>>(emptyMap())
    val selections = mutableListOf<Pair<TrackKind, String?>>()
    override fun selectTrack(kind: TrackKind, id: String?) { selections += kind to id }
    fun firstFrame() = listener!!.onFirstFrame()
    fun fail(code: String = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED") = listener!!.onError(code)
}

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
}
