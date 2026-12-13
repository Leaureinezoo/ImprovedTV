package app.improvedtv.core.xtream

import io.ktor.http.encodeURLParameter

/** Construit les URL de lecture Xtream. Ces URL contiennent les identifiants : ne jamais les journaliser. */
object StreamUrls {
    fun live(c: XtreamCredentials, streamId: Long, format: OutputFormat): String {
        val extension = when (format) {
            OutputFormat.TS -> "ts"
            OutputFormat.M3U8 -> "m3u8"
            OutputFormat.RTMP -> throw IllegalArgumentException("Le RTMP n'est pas pris en charge")
        }
        return "${prefix(c, "live")}/$streamId.$extension"
    }

    fun vod(c: XtreamCredentials, streamId: Long, containerExtension: String?): String =
        "${prefix(c, "movie")}/$streamId.${extension(containerExtension)}"

    fun episode(c: XtreamCredentials, episodeId: Long, containerExtension: String?): String =
        "${prefix(c, "series")}/$episodeId.${extension(containerExtension)}"

    private fun extension(containerExtension: String?): String =
        (containerExtension?.trim()?.trimStart('.')?.lowercase()?.takeIf { it.isNotEmpty() } ?: "mp4").encodeURLParameter()

    private fun prefix(c: XtreamCredentials, kind: String) =
        "${c.server.baseUrl}/$kind/${c.username.encodeURLParameter()}/${c.password.encodeURLParameter()}"
}
