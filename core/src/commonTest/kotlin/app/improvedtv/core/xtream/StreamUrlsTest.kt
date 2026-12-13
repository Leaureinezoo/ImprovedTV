package app.improvedtv.core.xtream

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StreamUrlsTest {
    private val c = XtreamCredentials(XtreamServer("http://d.tld"), "u@x", "p/q")

    @Test
    fun liveTs() = assertEquals("http://d.tld/live/u%40x/p%2Fq/12.ts", StreamUrls.live(c, 12, OutputFormat.TS))

    @Test
    fun liveHls() = assertEquals("http://d.tld/live/u%40x/p%2Fq/12.m3u8", StreamUrls.live(c, 12, OutputFormat.M3U8))

    @Test
    fun rtmpRejected() {
        assertFailsWith<IllegalArgumentException> { StreamUrls.live(c, 12, OutputFormat.RTMP) }
    }

    @Test
    fun vodUsesExtension() = assertEquals("http://d.tld/movie/u%40x/p%2Fq/9.mkv", StreamUrls.vod(c, 9, "mkv"))

    @Test
    fun vodDefaultsToMp4() = assertEquals("http://d.tld/movie/u%40x/p%2Fq/9.mp4", StreamUrls.vod(c, 9, null))

    @Test
    fun episodeUrl() = assertEquals("http://d.tld/series/u%40x/p%2Fq/1001.mkv", StreamUrls.episode(c, 1001, "mkv"))
}
