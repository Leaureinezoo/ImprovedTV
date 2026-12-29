package app.improvedtv.core.xtream

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveSessionTest {
    private val origin = "http://d.tld:80/live/u/p/7.m3u8"

    private fun engine(status: HttpStatusCode, location: String? = null) = MockEngine {
        respond("", status, if (location == null) headersOf() else headersOf(HttpHeaders.Location, location))
    }

    @Test
    fun returnsTheSessionAddressAndOpensTheOriginOnce() = runTest {
        val engine = engine(HttpStatusCode.Found, "http://e.tld/live/play/JETON/7")
        assertEquals("http://e.tld/live/play/JETON/7", LiveSession.open(HttpClient(engine), origin))
        // L'adresse de session n'est pas ouverte ici : c'est au lecteur de le faire.
        assertEquals(listOf(origin.replace(":80", "")), engine.requestHistory.map { it.url.toString() })
    }

    @Test
    fun relativeRedirectStaysOnTheSameServer() = runTest {
        val engine = engine(HttpStatusCode.Found, "/live/play/JETON/7?a=1")
        assertEquals("http://d.tld/live/play/JETON/7?a=1", LiveSession.open(HttpClient(engine), "http://d.tld/live/u/p/7.m3u8"))
    }

    @Test
    fun withoutRedirectThePlayerKeepsTheOrigin() = runTest {
        assertEquals(origin, LiveSession.open(HttpClient(engine(HttpStatusCode.OK)), origin))
        assertEquals(origin, LiveSession.open(HttpClient(engine(HttpStatusCode(509, ""))), origin))
    }

    @Test
    fun networkFailureLeavesTheOriginToThePlayer() = runTest {
        assertEquals(origin, LiveSession.open(HttpClient(MockEngine { error("réseau") }), origin))
    }
}
