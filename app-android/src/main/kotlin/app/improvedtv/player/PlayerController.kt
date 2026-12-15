package app.improvedtv.player

import android.view.SurfaceView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Chaîne (ou plus tard film) en cours de lecture. [url] : flux TS par défaut pour le direct. */
data class NowPlaying(val itemId: Long, val title: String, val url: String) {
    override fun toString(): String = "NowPlaying(itemId=$itemId, title=$title, url=…)"
}

/**
 * Lecteur unique de l'app (spec 1c) : l'aperçu et le plein écran affichent le même flux, seule la surface change.
 * Aucun flux n'est ouvert sans [play] ; un seul à la fois (abonnements à une connexion).
 * - le TS ne démarre pas : nouvel essai, une seule fois, dans l'autre format (M3U8) ;
 * - le direct se coupe en cours de lecture : jusqu'à [MAX_RECONNECTIONS] nouvelles tentatives espacées de 2 s ;
 * - l'app passe en arrière-plan : flux fermé (plus de son, connexion libérée), rouvert au retour.
 * Doit être utilisé depuis le fil principal.
 */
class PlayerController(
    private val scope: CoroutineScope,
    engineFactory: () -> PlaybackEngine,
) {
    private val engine: PlaybackEngine by lazy { engineFactory().also { it.listener = listener } }

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val _viewMode = MutableStateFlow<ViewMode?>(null)
    val viewMode: StateFlow<ViewMode?> = _viewMode.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)

    /** Code d'erreur affichable (jamais de message ni d'URL), ou [AUDIO_UNSUPPORTED]. */
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Infos techniques du flux en cours (crée le lecteur s'il ne l'est pas encore). */
    val techInfo: StateFlow<TechInfo> get() = engine.techInfo

    val videoAspect: StateFlow<Float?> get() = engine.videoAspect
    val tracks: StateFlow<Map<TrackKind, List<TrackOption>>> get() = engine.tracks

    fun selectTrack(kind: TrackKind, id: String?) = engine.selectTrack(kind, id)

    private val _contentFps = MutableStateFlow<Float?>(null)
    val contentFps: StateFlow<Float?> = _contentFps.asStateFlow()

    private var currentUrl: String? = null
    private var triedOtherFormat = false
    private var reconnections = 0
    /** Une image a déjà été affichée pour cette chaîne : une erreur est alors une coupure, pas un échec de démarrage. */
    private var everPlayed = false
    private var inBackground = false
    private var pending: Job? = null
    private var fpsPolling: Job? = null

    fun play(item: NowPlaying) {
        if (item == _nowPlaying.value && !inBackground) return
        _nowPlaying.value = item
        triedOtherFormat = false
        reconnections = 0
        everPlayed = false
        open(item.url)
    }

    fun attach(surface: SurfaceView?, mode: ViewMode) {
        engine.attach(surface)
        _viewMode.value = mode
    }

    fun detach(surface: SurfaceView?) = engine.detach(surface)

    /** Relance le flux en cours (Options > « Relancer le flux »). */
    fun restart() {
        val item = _nowPlaying.value ?: return
        triedOtherFormat = false
        reconnections = 0
        open(item.url)
    }

    fun stop() {
        pending?.cancel()
        fpsPolling?.cancel()
        if (_nowPlaying.value != null) engine.stop()
        _nowPlaying.value = null
        _viewMode.value = null
        _error.value = null
        _contentFps.value = null
        currentUrl = null
    }

    fun onAppBackground() {
        inBackground = true
        pending?.cancel()
        fpsPolling?.cancel()
        if (_nowPlaying.value != null) engine.stop()
    }

    fun onAppForeground() {
        if (!inBackground) return
        inBackground = false
        currentUrl?.let(::open)
    }

    private fun open(url: String) {
        pending?.cancel()
        currentUrl = url
        _error.value = null
        if (inBackground) return // ouvert au retour (onAppForeground) : jamais de son quand l'app n'est pas visible
        engine.load(url)
        startFpsPolling()
    }

    private fun startFpsPolling() {
        fpsPolling?.cancel()
        _contentFps.value = null
        fpsPolling = scope.launch {
            while (isActive) {
                delay(FPS_POLL_MS)
                engine.estimatedFps()?.let { if (it != _contentFps.value) _contentFps.value = it }
            }
        }
    }

    private val listener = object : PlaybackEngine.Listener {
        override fun onFirstFrame() {
            everPlayed = true
            reconnections = 0
        }

        override fun onError(code: String) {
            val url = currentUrl ?: return
            when {
                !everPlayed && !triedOtherFormat -> {
                    triedOtherFormat = true
                    open(otherFormat(url))
                }
                everPlayed && reconnections < MAX_RECONNECTIONS -> {
                    reconnections++
                    pending?.cancel()
                    pending = scope.launch {
                        delay(RECONNECT_DELAY_MS)
                        open(url)
                    }
                }
                else -> _error.value = code
            }
        }

        override fun onAudioSupport(hasAudio: Boolean, anySupported: Boolean) {
            if (hasAudio && !anySupported) _error.value = AUDIO_UNSUPPORTED
        }
    }

    companion object {
        const val AUDIO_UNSUPPORTED = "AUDIO_UNSUPPORTED"
        const val MAX_RECONNECTIONS = 3
        const val RECONNECT_DELAY_MS = 2_000L
        private const val FPS_POLL_MS = 2_000L

        fun otherFormat(url: String): String = when {
            url.endsWith(".ts") -> url.removeSuffix(".ts") + ".m3u8"
            url.endsWith(".m3u8") -> url.removeSuffix(".m3u8") + ".ts"
            else -> url
        }
    }
}
