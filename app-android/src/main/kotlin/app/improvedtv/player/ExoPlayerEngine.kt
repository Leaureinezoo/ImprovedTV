@file:androidx.annotation.OptIn(UnstableApi::class)

package app.improvedtv.player

import android.content.Context
import android.os.SystemClock
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Lecteur ExoPlayer (Media3) de l'app, sur SurfaceView (indispensable au HDR), avec les mesures de la sonde. */
class ExoPlayerEngine(context: Context) : PlaybackEngine {
    override var listener: PlaybackEngine.Listener? = null

    private val estimator = FrameRateEstimator()
    @Volatile private var declaredFps: Float? = null
    private var loadStartedAt = 0L

    private val _techInfo = MutableStateFlow(TechInfo())
    override val techInfo: StateFlow<TechInfo> = _techInfo.asStateFlow()

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            // Appelé sur le fil de lecture pour chaque image rendue : mesure de la cadence (le TS ne la déclare pas).
            setVideoFrameMetadataListener { presentationTimeUs, _, _, _ -> estimator.onFrame(presentationTimeUs) }
            addListener(playerListener())
            addAnalyticsListener(analytics())
        }

    override fun load(url: String) {
        estimator.reset()
        declaredFps = null
        _techInfo.value = TechInfo()
        loadStartedAt = SystemClock.elapsedRealtime()
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = true
    }

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun stop() = player.stop()

    override fun attach(surface: SurfaceView?) {
        if (surface == null) player.clearVideoSurface() else player.setVideoSurfaceView(surface)
    }

    override fun detach(surface: SurfaceView?) = player.clearVideoSurfaceView(surface)

    override fun estimatedFps(): Float? = declaredFps ?: estimator.estimate()

    private fun playerListener() = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            _techInfo.update { it.copy(timeToFirstFrameMs = SystemClock.elapsedRealtime() - loadStartedAt) }
            listener?.onFirstFrame()
        }

        override fun onPlayerError(error: PlaybackException) {
            listener?.onError(error.errorCodeName) // jamais le message : il peut contenir l'URL, donc les identifiants
        }

        // Un serveur de direct qui ferme la connexion donne « fin du flux », pas une erreur : c'est une coupure.
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) listener?.onError("STREAM_ENDED")
        }

        override fun onTracksChanged(tracks: Tracks) {
            val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            listener?.onAudioSupport(
                hasAudio = audio.isNotEmpty(),
                anySupported = audio.any { group -> (0 until group.length).any(group::isTrackSupported) },
            )
            _techInfo.update { it.copy(audioTracks = describeAudioTracks(tracks)) }
        }
    }

    private fun analytics() = object : AnalyticsListener {
        override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
            if (format.frameRate > 0) declaredFps = format.frameRate
            _techInfo.update {
                it.copy(
                    video = buildString {
                        append(format.sampleMimeType ?: "?")
                        format.codecs?.let { codecs -> append(" ($codecs)") }
                        append(" · ${format.width}x${format.height}")
                        if (format.frameRate > 0) append(" · ${"%.3f".format(format.frameRate)} im/s")
                    },
                    hdr = when {
                        format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
                        format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10 (PQ)"
                        format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
                        else -> "SDR"
                    },
                )
            }
        }

        override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
            _techInfo.update { it.copy(audio = "${format.sampleMimeType ?: "?"} · ${format.channelCount} canaux · ${format.sampleRate} Hz") }
        }

        override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            _techInfo.update { it.copy(videoDecoder = decoderName) }
        }

        override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
            _techInfo.update { it.copy(audioOutput = audioOutputLabel(audioTrackConfig.encoding)) }
        }

        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            _techInfo.update { it.copy(droppedFrames = it.droppedFrames + droppedFrames) }
        }

        override fun onBandwidthEstimate(eventTime: AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
            _techInfo.update { it.copy(bitrate = "${"%.1f".format(bitrateEstimate / 1_000_000.0)} Mbit/s") }
        }
    }

    private companion object {
        fun describeAudioTracks(tracks: Tracks): String = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { group ->
                (0 until group.length).map { i ->
                    val f = group.getTrackFormat(i)
                    val state = when {
                        group.isTrackSelected(i) -> "lue"
                        group.isTrackSupported(i) -> "disponible"
                        else -> "non prise en charge"
                    }
                    listOfNotNull(f.sampleMimeType, "${f.channelCount} can.", f.language, state).joinToString(" ")
                }
            }
            .joinToString(" ; ").ifEmpty { "aucune" }

        /** Encodage envoyé à la sortie audio : compressé = transmis tel quel à l'ampli, PCM = décodé par l'appareil. */
        fun audioOutputLabel(encoding: Int): String = when (encoding) {
            C.ENCODING_AC3 -> "AC3 transmis (passthrough)"
            C.ENCODING_E_AC3 -> "E-AC3 transmis (passthrough)"
            C.ENCODING_E_AC3_JOC -> "E-AC3 Atmos transmis (passthrough)"
            C.ENCODING_AC4 -> "AC4 transmis (passthrough)"
            C.ENCODING_DTS, C.ENCODING_DTS_HD -> "DTS transmis (passthrough)"
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> "PCM (décodé par l'appareil)"
            else -> "encodage $encoding"
        }
    }
}
