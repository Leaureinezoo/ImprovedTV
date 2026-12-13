package app.improvedtv.core.xtream

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XtreamShortEpgTest {
    @Test
    fun decodesBase64AndTimestamps() = runTest {
        val p = clientReturning(SHORT_EPG).shortEpg(1).first()
        assertEquals("Le JT", p.title)
        assertEquals("Infos", p.description)
        assertEquals("tf1.fr", p.channelId)
        assertEquals(1797188400L, p.startEpochSeconds)
        assertEquals(1797192000L, p.stopEpochSeconds)
    }

    @Test
    fun nonBase64TitleKeptAsIsAndEmptyDescriptionIsNull() = runTest {
        val p = clientReturning(SHORT_EPG).shortEpg(1)[1]
        assertEquals("pas du base64 !", p.title)
        assertNull(p.description)
    }

    @Test
    fun invalidEntriesSkipped() = runTest { assertEquals(2, clientReturning(SHORT_EPG).shortEpg(1).size) }

    @Test
    fun emptyListings() = runTest { assertTrue(clientReturning("""{"epg_listings":[]}""").shortEpg(1).isEmpty()) }
}
