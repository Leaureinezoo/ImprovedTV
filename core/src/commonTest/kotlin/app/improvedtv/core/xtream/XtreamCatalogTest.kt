package app.improvedtv.core.xtream

import app.improvedtv.core.model.Category
import app.improvedtv.core.model.LiveChannel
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
}
