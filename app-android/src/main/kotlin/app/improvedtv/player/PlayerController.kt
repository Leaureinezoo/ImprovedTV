package app.improvedtv.player

import app.improvedtv.core.player.ViewMode
import androidx.media3.common.text.Cue
import android.view.SurfaceView
import app.improvedtv.core.player.PlaybackRecovery
import app.improvedtv.core.player.RecoveryAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import app.improvedtv.core.userdata.EpisodeRef
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PlayKind { LIVE, MOVIE, EPISODE }

/**
 * Ce qui est lu : chaîne, film ou épisode. [url] : flux TS par défaut pour le direct ; elle contient les identifiants
 * et n'apparaît jamais dans toString. [startPositionMs] : reprise d'un film ou d'un épisode.
 */
data class NowPlaying(
    val itemId: Long,
    val title: String,
    val url: String,
    val kind: PlayKind = PlayKind.LIVE,
    val startPositionMs: Long = 0,
    val episode: EpisodeRef? = null,
) {
    override fun toString(): String = "NowPlaying(itemId=$itemId, title=$title, kind=$kind, url=…)"
}

/** Reçoit la position d'un film ou d'un épisode à enregistrer (arrêt, arrière-plan, fin). Voir [ProgressSaver]. */
fun interface ProgressSink {
    fun save(item: NowPlaying, positionMs: Long, durationMs: Long)
}

/**
 * Lecteur unique de l'app (spec 1c) : l'aperçu et le plein écran affichent le même flux, seule la surface change.
 * Aucun flux n'est ouvert sans [play] ; un seul à la fois (abonnements à une connexion).
 * - le TS ne démarre pas : nouvel essai, une seule fois, dans l'autre format (M3U8) ;
 * - le direct se coupe en cours de lecture : jusqu'à [MAX_RECONNECTIONS] nouvelles tentatives espacées de 2 s ; fermé
 *   sans cesse par le serveur, il s'arrête ([USED_ELSEWHERE]) jusqu'à ce que la chaîne soit choisie à nouveau ;
 * - l'app passe en arrière-plan : flux fermé (plus de son, connexion libérée), rouvert au retour.
 * Films et épisodes (phase 1c-2) : départ à la position de reprise, pause, déplacement ; une coupure après la première
 * image rouvre le flux à la dernière position (pas de secours M3U8) ; la fin du flux est une fin de lecture ([ended]).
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

    /** Sous-titres à afficher par-dessus la vidéo. */
    val cues: StateFlow<List<Cue>> get() = engine.cues

    fun selectTrack(kind: TrackKind, id: String?) = engine.selectTrack(kind, id)

    /** Lecture en cours (crée le lecteur s'il ne l'est pas encore). */
    val playing: StateFlow<Boolean> get() = engine.playing

    private val _ended = MutableSharedFlow<NowPlaying>(extraBufferCapacity = 1)

    /** Fin d'un film ou d'un épisode (épisode suivant, retour à la liste). */
    val ended: SharedFlow<NowPlaying> = _ended

    /** Branché par [ProgressSaver] : position à enregistrer à l'arrêt, en arrière-plan et à la fin. */
    var progressSink: ProgressSink? = null

    fun positionMs(): Long = engine.positionMs()
    fun durationMs(): Long = engine.durationMs()

    fun togglePause() {
        if (engine.playing.value) {
            userPaused = true
            engine.pause()
        } else {
            userPaused = false
            engine.play()
        }
    }

    /** Déplacement absolu (barre de progression). */
    fun seekTo(positionMs: Long) = engine.seekTo(positionMs.coerceAtLeast(0))

    /** Déplacement relatif (±10 s…), borné au début et à la fin du titre. */
    fun seekBy(deltaMs: Long) {
        val duration = engine.durationMs()
        val target = (engine.positionMs() + deltaMs).coerceAtLeast(0).let { if (duration > 0) it.coerceAtMost(duration) else it }
        engine.seekTo(target)
    }

    private val _contentFps = MutableStateFlow<Float?>(null)
    val contentFps: StateFlow<Float?> = _contentFps.asStateFlow()

    private var currentUrl: String? = null
    /** Reprise après une coupure (règles du cœur, partagées avec l'Apple TV). */
    private var recovery = PlaybackRecovery(isVod = false, canTryOtherFormat = true)
    /** Une image a déjà été affichée pour cette chaîne : une erreur est alors une coupure, pas un échec de démarrage. */
    private val everPlayed: Boolean get() = recovery.everPlayed
    private var inBackground = false
    private var pending: Job? = null
    /** Film ou épisode : position où rouvrir après une coupure ou un retour au premier plan. */
    private var reopenAt = 0L
    /** Mis en pause par l'utilisateur : une réouverture (retour au premier plan, coupure) reste en pause. */
    private var userPaused = false
    private var fpsPolling: Job? = null

    fun play(item: NowPlaying) {
        if (item == _nowPlaying.value && !inBackground) {
            if (_error.value == USED_ELSEWHERE) restart() // reprise demandée par l'utilisateur
            return
        }
        _nowPlaying.value = item
        recovery = PlaybackRecovery(isVod = item.isVod, canTryOtherFormat = true)
        userPaused = false
        open(item.url, item.startPositionMs)
    }

    fun attach(surface: SurfaceView?, mode: ViewMode) {
        engine.attach(surface)
        _viewMode.value = mode
    }

    fun detach(surface: SurfaceView?) = engine.detach(surface)

    /** Relance le flux en cours (Options > « Relancer le flux »). */
    fun restart() {
        val item = _nowPlaying.value ?: return
        recovery.restart()
        open(item.url, if (item.isVod) engine.positionMs() else 0)
    }

    fun stop() {
        reportProgress()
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
        if (!inBackground) reportProgress()
        _nowPlaying.value?.takeIf { it.isVod && everPlayed }?.let { reopenAt = engine.positionMs() }
        inBackground = true
        pending?.cancel()
        fpsPolling?.cancel()
        if (_nowPlaying.value != null) engine.stop()
    }

    fun onAppForeground() {
        if (!inBackground) return
        inBackground = false
        currentUrl?.let { open(it, reopenAt) }
    }

    private fun open(url: String, startAt: Long = 0) {
        pending?.cancel()
        currentUrl = url
        reopenAt = startAt
        _error.value = null
        if (inBackground) return // ouvert au retour (onAppForeground) : jamais de son quand l'app n'est pas visible
        engine.load(url, playWhenReady = !userPaused)
        if (startAt > 0) engine.seekTo(startAt)
        startFpsPolling()
    }

    /** Film ou épisode en cours : position transmise au [progressSink] (le direct n'est jamais enregistré). */
    private fun reportProgress(atEnd: Boolean = false) {
        val item = _nowPlaying.value?.takeIf { it.isVod && everPlayed } ?: return
        val duration = engine.durationMs()
        progressSink?.save(item, if (atEnd) duration else engine.positionMs(), duration)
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
        override fun onFirstFrame() = recovery.onFirstFrame()

        override fun onEnded() {
            val item = _nowPlaying.value ?: return
            if (!item.isVod) {
                recover(recovery.onEnded(0, 0), "STREAM_ENDED") // un direct qui s'arrête est une coupure
                return
            }
            val duration = engine.durationMs()
            // Un serveur qui ferme la connexion peut ressembler à une fin : loin de la fin, c'est une coupure.
            val action = recovery.onEnded(engine.positionMs(), duration)
            val url = currentUrl
            if (action is RecoveryAction.Reconnect && url != null) {
                reconnect(url, keepPosition = true)
                return
            }
            pending?.cancel()
            if (duration > 0) reportProgress(atEnd = true) // durée inconnue : la reprise enregistrée est gardée
            _ended.tryEmit(item)
        }

        override fun onError(code: String) = recover(recovery.onError(), code)

        private fun recover(action: RecoveryAction, code: String) {
            val url = currentUrl ?: return
            when (action) {
                is RecoveryAction.Reconnect -> reconnect(url, action.keepPosition)
                RecoveryAction.OtherFormat -> open(otherFormat(url))
                RecoveryAction.UsedElsewhere -> _error.value = USED_ELSEWHERE
                RecoveryAction.GiveUp, RecoveryAction.Finished -> _error.value = code
            }
        }

        /** Coupure : flux rouvert après un court délai (un film, à la même position). */
        private fun reconnect(url: String, keepPosition: Boolean) {
            val position = if (keepPosition) engine.positionMs() else 0L
            pending?.cancel()
            pending = scope.launch {
                delay(RECONNECT_DELAY_MS)
                open(url, position)
            }
        }

        override fun onAudioSupport(hasAudio: Boolean, anySupported: Boolean) {
            if (hasAudio && !anySupported) _error.value = AUDIO_UNSUPPORTED
        }
    }

    private val NowPlaying.isVod: Boolean get() = kind != PlayKind.LIVE

    companion object {
        const val AUDIO_UNSUPPORTED = "AUDIO_UNSUPPORTED"
        const val USED_ELSEWHERE = "USED_ELSEWHERE"
        const val MAX_RECONNECTIONS = PlaybackRecovery.MAX_RECONNECTIONS
        const val RECONNECT_DELAY_MS = PlaybackRecovery.RECONNECT_DELAY_MS
        private const val FPS_POLL_MS = 2_000L

        fun otherFormat(url: String): String = when {
            url.endsWith(".ts") -> url.removeSuffix(".ts") + ".m3u8"
            url.endsWith(".m3u8") -> url.removeSuffix(".m3u8") + ".ts"
            else -> url
        }
    }
}
