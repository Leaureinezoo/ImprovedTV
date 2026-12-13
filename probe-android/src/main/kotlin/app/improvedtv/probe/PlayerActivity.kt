@file:androidx.annotation.OptIn(UnstableApi::class)

package app.improvedtv.probe

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.ui.PlayerView

/** Lecteur de la sonde : ExoPlayer sur SurfaceView (indispensable au HDR) + panneau technique. */
class PlayerActivity : ComponentActivity() {
    private lateinit var player: ExoPlayer
    private val info = TechInfo()
    private var url by mutableStateOf("")
    private var frameRateMatching by mutableStateOf(true)
    private var prepareStartedAt = 0L
    private var lastContentFps = -1f
    private var declaredFps = -1f
    private val fpsEstimator = FrameRateEstimator()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Toutes les 2 s : publie la cadence mesurée et, si le flux ne la déclare pas, s'en sert pour le calage. */
    private val fpsPoller = object : Runnable {
        override fun run() {
            fpsEstimator.estimate()?.let { fps ->
                info.measuredFps = "%.3f im/s".format(fps)
                if (declaredFps <= 0f && fps != lastContentFps) {
                    lastContentFps = fps
                    applyFrameRateMatching()
                }
            }
            mainHandler.postDelayed(this, 2_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        url = intent.getStringExtra(EXTRA_URL) ?: return finish()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val isLive = intent.getBooleanExtra(EXTRA_IS_LIVE, false)

        player = ExoPlayer.Builder(this).build().apply {
            addAnalyticsListener(listener)
            // Appelé sur le fil de lecture pour chaque image rendue.
            setVideoFrameMetadataListener { presentationTimeUs, _, _, _ -> fpsEstimator.onFrame(presentationTimeUs) }
            playWhenReady = true
        }
        start()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { ctx -> PlayerView(ctx).apply { player = this@PlayerActivity.player } },
                        modifier = Modifier.fillMaxSize(),
                    )
                    Column(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(16.dp)) {
                        Text(title, color = androidx.compose.ui.graphics.Color.White)
                        TechOverlay(info)
                    }
                    Row(
                        Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = ::start) { Text("Relancer") }
                        FilterChip(
                            selected = frameRateMatching,
                            onClick = { frameRateMatching = !frameRateMatching; applyFrameRateMatching() },
                            label = { Text("Calage de cadence") },
                        )
                        if (isLive) {
                            FilterChip(
                                selected = url.endsWith(".ts"),
                                onClick = { url = toggleLiveFormat(url); start() },
                                label = { Text(if (url.endsWith(".ts")) "TS" else "M3U8") },
                            )
                        }
                    }
                }
            }
        }
    }

    /** (Re)lance la lecture de [url] et remet les mesures à zéro. */
    private fun start() {
        info.error = ""
        info.droppedFrames = 0
        info.timeToFirstFrame = "…"
        info.measuredFps = "…"
        fpsEstimator.reset()
        declaredFps = -1f
        lastContentFps = -1f
        player.stop()
        player.setMediaItem(MediaItem.fromUri(url))
        prepareStartedAt = SystemClock.elapsedRealtime()
        player.prepare()
    }

    private fun currentDisplay(): Display =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display!! else @Suppress("DEPRECATION") windowManager.defaultDisplay

    private fun Display.Mode.toInfo() = DisplayModeInfo(modeId, physicalWidth, physicalHeight, refreshRate)

    private fun applyFrameRateMatching() {
        val display = currentDisplay()
        val current = display.mode
        val target = if (frameRateMatching) {
            DisplayModeSelector.choose(display.supportedModes.map { it.toInfo() }, current.toInfo(), lastContentFps)
        } else {
            null
        }
        val wanted = target?.modeId ?: if (frameRateMatching) window.attributes.preferredDisplayModeId else 0
        if (window.attributes.preferredDisplayModeId != wanted) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = wanted }
        }
        info.frameRateMatching = when {
            !frameRateMatching -> "désactivé"
            lastContentFps <= 0f -> "cadence du contenu inconnue"
            target == null -> "pas de bascule (déjà adapté ou aucun mode convenable)"
            else -> "bascule vers ${target.width}x${target.height} @ ${"%.3f".format(target.refreshRate)} Hz"
        }
        refreshDisplayInfo()
    }

    private fun refreshDisplayInfo() {
        val mode = currentDisplay().mode
        info.display = "${mode.physicalWidth}x${mode.physicalHeight} @ ${"%.3f".format(mode.refreshRate)} Hz"
    }

    private val listener = object : AnalyticsListener {
        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            info.video = buildString {
                append(format.sampleMimeType ?: "?")
                format.codecs?.let { append(" ($it)") }
                append(" · ${format.width}x${format.height}")
                if (format.frameRate > 0) append(" · ${"%.3f".format(format.frameRate)} im/s")
            }
            info.hdr = when {
                format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
                format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10 (PQ)"
                format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
                format.colorInfo == null -> "SDR (non signalé)"
                else -> "SDR"
            }
            if (format.frameRate > 0 && format.frameRate != lastContentFps) {
                declaredFps = format.frameRate
                lastContentFps = format.frameRate
                applyFrameRateMatching()
            }
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            info.audio = "${format.sampleMimeType ?: "?"} · ${format.channelCount} canaux · ${format.sampleRate} Hz"
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            info.videoDecoder = decoderName
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            info.audioDecoder = decoderName
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) {
            info.audioOutput = audioOutputLabel(audioTrackConfig.encoding)
        }

        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            info.droppedFrames += droppedFrames
        }

        override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
            info.timeToFirstFrame = "${SystemClock.elapsedRealtime() - prepareStartedAt} ms"
            refreshDisplayInfo()
        }

        override fun onBandwidthEstimate(
            eventTime: AnalyticsListener.EventTime,
            totalLoadTimeMs: Int,
            totalBytesLoaded: Long,
            bitrateEstimate: Long,
        ) {
            info.bitrate = "${"%.1f".format(bitrateEstimate / 1_000_000.0)} Mbit/s"
        }

        override fun onVideoSizeChanged(eventTime: AnalyticsListener.EventTime, videoSize: VideoSize) {
            refreshDisplayInfo()
        }

        override fun onTracksChanged(eventTime: AnalyticsListener.EventTime, tracks: Tracks) {
            info.audioTracks = describeAudioTracks(tracks)
        }

        override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
            // Seulement le code : le message d'erreur peut contenir l'URL, donc les identifiants.
            info.error = error.errorCodeName
        }
    }

    // Sans cela, la lecture (et le son) continuait après avoir quitté l'app.
    override fun onStart() {
        super.onStart()
        if (::player.isInitialized) player.play()
        mainHandler.post(fpsPoller)
    }

    override fun onStop() {
        mainHandler.removeCallbacks(fpsPoller)
        if (::player.isInitialized) player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_IS_LIVE = "isLive"

        fun start(context: Context, url: String, title: String, isLive: Boolean) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java)
                    .putExtra(EXTRA_URL, url)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_IS_LIVE, isLive),
            )
        }

        /** Pistes audio du flux, avec leur prise en charge par l'appareil (✗ = pas de décodeur → pas de son). */
        fun describeAudioTracks(tracks: Tracks): String {
            val lines = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { group ->
                (0 until group.length).map { i ->
                    val f = group.getTrackFormat(i)
                    val state = when {
                        group.isTrackSelected(i) -> "✓ lue"
                        group.isTrackSupported(i) -> "○ disponible"
                        else -> "✗ non prise en charge"
                    }
                    "${f.sampleMimeType ?: "?"} ${f.channelCount} can. ${f.language ?: ""} $state".replace("  ", " ")
                }
            }
            return lines.joinToString(" ; ").ifEmpty { "aucune" }
        }

        fun toggleLiveFormat(url: String): String = when {
            url.endsWith(".ts") -> url.removeSuffix(".ts") + ".m3u8"
            url.endsWith(".m3u8") -> url.removeSuffix(".m3u8") + ".ts"
            else -> url
        }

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
