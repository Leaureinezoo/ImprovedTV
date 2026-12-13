package app.improvedtv.core.xtream

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Revue finale 1b, C1 : avec le vrai moteur HTTP, un guide long à télécharger (débit faible) ou lent à démarrer
 * (le panneau prépare le fichier) ne doit pas échouer sur les délais d'expiration prévus pour les petites requêtes.
 */
class XtreamDownloadTimeoutTest {
    private val target = Path(SystemTemporaryDirectory, "xmltv-timeout-${Random.nextLong()}.xml")
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = Executors.newCachedThreadPool() }

    @AfterTest
    fun cleanup() {
        server.stop(0)
        SystemFileSystem.delete(target, mustExist = false)
    }

    private fun serve(firstByteDelayMs: Long, chunks: Int, chunkDelayMs: Long) {
        server.createContext("/xmltv.php") { exchange ->
            Thread.sleep(firstByteDelayMs)
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { out ->
                repeat(chunks) {
                    out.write(ByteArray(1_000) { 'x'.code.toByte() })
                    out.flush()
                    Thread.sleep(chunkDelayMs)
                }
            }
        }
        server.start()
    }

    private fun clientFor(http: HttpClient) =
        XtreamClient(XtreamCredentials(XtreamServer("http://127.0.0.1:${server.address.port}"), "u", "p"), http)

    @Test
    fun slowBodyIsNotCutByTheRequestTimeout() = runBlocking {
        serve(firstByteDelayMs = 0, chunks = 4, chunkDelayMs = 500) // ~2 s au total
        val http = HttpClient(OkHttp) { install(HttpTimeout) { requestTimeoutMillis = 500 } }
        assertEquals(4_000L, clientFor(http).downloadXmltv(target))
    }

    @Test
    fun slowFirstByteWithProductionClient() = runBlocking {
        serve(firstByteDelayMs = 11_000, chunks = 1, chunkDelayMs = 0) // au-delà des 10 s par défaut d'OkHttp
        assertEquals(1_000L, clientFor(createHttpClient()).downloadXmltv(target))
    }
}
