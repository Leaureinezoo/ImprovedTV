package app.improvedtv.player

import kotlinx.coroutines.flow.MutableStateFlow

/** Moteur simulé : compte les ouvertures de flux et laisse le test déclencher image, erreur, fin, pistes audio. */
internal class FakeEngine : PlaybackEngine {
    val loads = mutableListOf<String>()
    val seeks = mutableListOf<Long>()
    var stops = 0
    var paused = false
    var position = 0L
    var duration = 6_000_000L
    override var listener: PlaybackEngine.Listener? = null
    override val playing = MutableStateFlow(false)
    override fun load(url: String, playWhenReady: Boolean) { loads += url; paused = !playWhenReady }
    override fun play() { paused = false; playing.value = true }
    override fun pause() { paused = true; playing.value = false }
    override fun stop() { stops++; playing.value = false }
    override fun seekTo(positionMs: Long) { seeks += positionMs; position = positionMs }
    override fun positionMs(): Long = position
    override fun durationMs(): Long = duration
    override fun attach(surface: android.view.SurfaceView?) {}
    override fun detach(surface: android.view.SurfaceView?) {}
    override fun estimatedFps(): Float? = null
    override val techInfo = MutableStateFlow(TechInfo())
    override val videoAspect = MutableStateFlow<Float?>(null)
    override val tracks = MutableStateFlow<Map<TrackKind, List<TrackOption>>>(emptyMap())
    override val cues = MutableStateFlow<List<androidx.media3.common.text.Cue>>(emptyList())
    val selections = mutableListOf<Pair<TrackKind, String?>>()
    override fun selectTrack(kind: TrackKind, id: String?) { selections += kind to id }
    fun firstFrame() = listener!!.onFirstFrame()
    fun fail(code: String = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED") = listener!!.onError(code)
}
