package app.improvedtv.core.xtream

import app.improvedtv.core.model.Category
import app.improvedtv.core.model.LiveChannel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class XtreamCatalogTest {
    @Test
    fun liveStreamsToleratesMixedTypes() = runTest {
        val list = clientReturning(LIVE_MIXED).liveStreams()
        assertEquals(LiveChannel(12, "🇫🇷 FR | TF1 FHD", "5", null, "tf1.fr", true, 7), list[0])
        assertEquals(13L, list[1].streamId)
        assertFalse(list[1].hasArchive)
        assertNull(list[1].categoryId)
    }

    @Test
    fun vodKeepsExtensionAndTmdb() = runTest {
        val v = clientReturning(VOD_TWO).vodStreams()
        assertEquals("mkv", v[0].containerExtension)
        assertEquals(693134L, v[0].tmdbId)
        assertNull(v[1].tmdbId)
    }

    @Test
    fun skipsEntriesWithoutStreamId() = runTest {
        assertEquals(1, clientReturning(LIVE_ONE_BROKEN).liveStreams().size)
    }

    @Test
    fun categoriesAcceptNumericIds() = runTest {
        assertEquals(
            listOf(Category("5", "FR | Généraliste"), Category("6", "DE | Allgemein")),
            clientReturning(CATEGORIES).liveCategories(),
        )
    }

    @Test
    fun htmlThrowsRedactedXtreamException() = runTest {
        val e = assertFailsWith<XtreamException> { clientReturning("<html/>").liveCategories() }
        assertFalse("secret" in e.reason)
    }

    @Test
    fun networkErrorThrowsRedactedXtreamException() = runTest {
        val e = assertFailsWith<XtreamException> {
            clientThrowing(kotlinx.io.IOException("http://d.tld/player_api.php?username=moi&password=secret")).vodStreams()
        }
        assertFalse("secret" in e.reason)
        assertFalse("moi" in e.reason)
    }

    /** Phase 1c-2 : date d'ajout, pour « Ajoutés récemment ». */
    @Test
    fun vodAddedDateParsed() = runTest {
        val v = clientReturning("""[{"stream_id":1,"name":"A","added":"1765000000"},{"stream_id":2,"name":"B","added":""},{"stream_id":3,"name":"C"}]""").vodStreams()
        assertEquals(listOf(1_765_000_000L, null, null), v.map { it.addedAtEpochSeconds })
    }

    @Test
    fun seriesLastModifiedParsed() = runTest {
        val s = clientReturning("""[{"series_id":3,"name":"Lupin","last_modified":"1765000100"},{"series_id":4,"name":"X","last_modified":0}]""")
            .seriesFlow().toList()
        assertEquals(listOf(1_765_000_100L, null), s.map { it.addedAtEpochSeconds })
    }
}
