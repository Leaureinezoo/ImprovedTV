@file:androidx.annotation.OptIn(UnstableApi::class)

package app.improvedtv.player

import androidx.media3.common.text.CueGroup
import androidx.media3.common.text.Cue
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
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/** Lecteur ExoPlayer (Media3) de l'app, sur SurfaceView (indispensable au HDR), avec les mesures de la sonde. */
class ExoPlayerEngine(context: Context) : PlaybackEngine {
    override var listener: PlaybackEngine.Listener? = null

    private val estimator = FrameRateEstimator()
    @Volatile private var declaredFps: Float? = null
    private var loadStartedAt = 0L

    private val _techInfo = MutableStateFlow(TechInfo())
    override val techInfo: StateFlow<TechInfo> = _techInfo.asStateFlow()

    private val _videoAspect = MutableStateFlow<Float?>(null)
    override val videoAspect: StateFlow<Float?> = _videoAspect.asStateFlow()

    private val _playing = MutableStateFlow(false)
    override val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _cues = MutableStateFlow<List<Cue>>(emptyList())
    override val cues: StateFlow<List<Cue>> = _cues.asStateFlow()
    private val _tracks = MutableStateFlow<Map<TrackKind, List<TrackOption>>>(emptyMap())
    override val tracks: StateFlow<Map<TrackKind, List<TrackOption>>> = _tracks.asStateFlow()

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

    override fun load(url: String, playWhenReady: Boolean) {
        estimator.reset()
        declaredFps = null
        _videoAspect.value = null
        _tracks.value = emptyMap()
        _cues.value = emptyList()
        _techInfo.value = TechInfo()
        loadStartedAt = SystemClock.elapsedRealtime()
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = playWhenReady
    }

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun stop() {
        player.stop()
        _cues.value = emptyList()
    }
    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    override fun positionMs(): Long = player.currentPosition.coerceAtLeast(0)
    override fun durationMs(): Long = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0

    override fun attach(surface: SurfaceView?) {
        if (surface == null) player.clearVideoSurface() else player.setVideoSurfaceView(surface)
    }

    override fun detach(surface: SurfaceView?) = player.clearVideoSurfaceView(surface)

    override fun estimatedFps(): Float? = declaredFps ?: estimator.estimate()

    override fun selectTrack(kind: TrackKind, id: String?) {
        val type = kind.mediaType()
        val builder = player.trackSelectionParameters.buildUpon()
        if (id == null) {
            if (kind == TrackKind.TEXT) builder.setTrackTypeDisabled(type, true) else builder.clearOverridesOfType(type)
        } else {
            val (groupIndex, trackIndex) = id.split(':').map(String::toInt)
            val group = player.currentTracks.groups.getOrNull(groupIndex) ?: return
            builder.setTrackTypeDisabled(type, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun playerListener() = object : Player.Listener {
        // Sans PlayerView, rien n'affiche les sous-titres : ils sont dessinés par VideoSurface.
        override fun onCues(cueGroup: CueGroup) {
            _cues.value = cueGroup.cues
        }

        override fun onRenderedFirstFrame() {
            _techInfo.update { it.copy(timeToFirstFrameMs = SystemClock.elapsedRealtime() - loadStartedAt) }
            listener?.onFirstFrame()
        }

        override fun onPlayerError(error: PlaybackException) {
            listener?.onError(error.errorCodeName) // jamais le message : il peut contenir l'URL, donc les identifiants
        }

        // Fin du flux : fin d'un film ou d'un épisode ; pour le direct, le contrôleur y voit une coupure.
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) listener?.onEnded()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playing.value = isPlaying
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                _videoAspect.value = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            _tracks.value = TrackKind.entries.associateWith { kind -> trackOptions(tracks, kind) }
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
        fun TrackKind.mediaType() = when (this) {
            TrackKind.AUDIO -> C.TRACK_TYPE_AUDIO
            TrackKind.TEXT -> C.TRACK_TYPE_TEXT
        }

        fun trackOptions(tracks: Tracks, kind: TrackKind): List<TrackOption> =
            tracks.groups.withIndex().filter { it.value.type == kind.mediaType() }.flatMap { (groupIndex, group) ->
                (0 until group.length).map { i ->
                    TrackOption("$groupIndex:$i", trackLabel(group.getTrackFormat(i), kind), group.isTrackSelected(i), group.isTrackSupported(i))
                }
            }

        /** « Français · 5.1 · Dolby Digital Plus » : langue en français, canaux et format pour l'audio. */
        fun trackLabel(format: Format, kind: TrackKind): String {
            val language = format.language?.takeIf { it != "und" && it.isNotBlank() }
                ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.FRENCH).replaceFirstChar(Char::titlecase) }
            val parts = mutableListOf<String>()
            parts += format.label ?: language ?: "Piste inconnue"
            if (format.label != null && language != null && language !in format.label!!) parts += language
            if (kind == TrackKind.AUDIO) {
                when (format.channelCount) {
                    1 -> parts += "mono"
                    2 -> parts += "stéréo"
                    6 -> parts += "5.1"
                    8 -> parts += "7.1"
                }
                when (format.sampleMimeType) {
                    MimeTypes.AUDIO_AC3 -> parts += "Dolby Digital"
                    MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> parts += "Dolby Digital Plus"
                    MimeTypes.AUDIO_AC4 -> parts += "Dolby AC-4"
                    MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> parts += "DTS"
                }
            }
            return parts.joinToString(" · ")
        }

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
