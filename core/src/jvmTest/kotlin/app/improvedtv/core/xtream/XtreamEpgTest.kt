package app.improvedtv.core.xtream

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class XtreamEpgTest {
    private val target = Path(SystemTemporaryDirectory, "xmltv-dl-${Random.nextLong()}.xml")

    @AfterTest
    fun cleanup() = SystemFileSystem.delete(target, mustExist = false)

    private fun client(status: HttpStatusCode = HttpStatusCode.OK, body: ByteArray = ByteArray(0)) =
        XtreamClient(CREDS, HttpClient(MockEngine { request ->
            check(request.url.encodedPath.endsWith("/xmltv.php"))
            respond(body, status)
        }))

    @Test
    fun downloadWritesWholeBody() = runTest {
        val body = Random(1).nextBytes(3 * 1024 * 1024)
        val written = client(body = body).downloadXmltv(target)
        assertEquals(body.size.toLong(), written)
        assertContentEquals(body, SystemFileSystem.source(target).buffered().use { it.readByteArray() })
    }

    @Test
    fun httpErrorRemovesPartialFileAndThrows() = runTest {
        assertFailsWith<XtreamException> { client(status = HttpStatusCode.InternalServerError, body = "oups".encodeToByteArray()).downloadXmltv(target) }
        assertFalse(SystemFileSystem.exists(target))
    }

    @Test
    fun networkErrorIsRedacted() = runTest {
        val failing = XtreamClient(CREDS, HttpClient(MockEngine { throw kotlinx.io.IOException("http://d.tld/xmltv.php?username=moi&password=secret") }))
        val e = assertFailsWith<XtreamException> { failing.downloadXmltv(target) }
        assertFalse("secret" in e.reason)
        assertFalse("moi" in e.reason)
        assertFalse(SystemFileSystem.exists(target))
    }

    /** Phase 1c : une erreur grave de la JVM (mémoire épuisée…) n'est pas maquillée en erreur réseau. */
    @Test
    fun outOfMemoryIsNotConverted() = runTest {
        val failing = XtreamClient(CREDS, HttpClient(MockEngine { throw OutOfMemoryError("test") }))
        assertFailsWith<OutOfMemoryError> { failing.downloadXmltv(target) }
        assertFailsWith<OutOfMemoryError> { failing.liveCategories() }
    }
}
