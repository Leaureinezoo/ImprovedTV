package app.improvedtv.core.xtream

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class XtreamFlowTest {
    @Test
    fun liveFlowMatchesList() = runTest {
        assertEquals(clientReturning(LIVE_MIXED).liveStreams(), clientReturning(LIVE_MIXED).liveStreamsFlow().toList())
    }

    @Test
    fun flowErrorIsRedactedXtreamException() = runTest {
        val e = assertFailsWith<XtreamException> { clientReturning("<html/>").vodStreamsFlow().toList() }
        assertFalse("secret" in e.reason)
    }
}
