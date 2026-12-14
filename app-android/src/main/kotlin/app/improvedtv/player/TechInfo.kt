package app.improvedtv.player

/** Options > « Infos techniques » : ce que lit vraiment l'appareil (repris de la sonde). */
data class TechInfo(
    val video: String = "—",
    val videoDecoder: String = "—",
    val hdr: String = "—",
    val audio: String = "—",
    val audioTracks: String = "—",
    val audioOutput: String = "—",
    val droppedFrames: Long = 0,
    val bitrate: String = "—",
    val timeToFirstFrameMs: Long? = null,
)
