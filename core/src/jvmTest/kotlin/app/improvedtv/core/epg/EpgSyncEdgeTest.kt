package app.improvedtv.core.epg

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.SYNC_CREDS
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.catalog.xtreamResponding
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.xtream.XtreamClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import java.io.File
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/** Revue finale 1b : I1 (guide vide enregistré « frais ») et I4 (annulation ignorée pendant l'analyse). */
class EpgSyncEdgeTest {
    private val t = TestDatabase()
    private val settings = LanguageSettings(t.db)
    private val store = EpgStore(t.db)
    private val cacheDir = Path(SystemTemporaryDirectory, "epg-edge-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val sync = EpgSync(t.db, store, settings, cacheDir, { NOW })
    private val p = 1L

    @AfterTest
    fun cleanup() {
        SystemFileSystem.list(cacheDir).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(cacheDir)
    }

    private suspend fun prepareCatalog() {
        CatalogSync(CatalogStore(t.db), settings) { NOW }.refresh(p, xtreamResponding(EPG_CATALOG), setOf(CatalogKind.LIVE))
    }

    @Test
    fun withoutShownChannelsNothingIsDownloadedAndGuideIsUnavailable() = runTest {
        var guideRequests = 0
        val client = XtreamClient(SYNC_CREDS, HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/xmltv.php")) guideRequests++
            respond(EVENING)
        }))
        val report = sync.refresh(p, client)
        assertEquals(0, report.programmeCount)
        assertEquals(0, guideRequests)
        // Révision du 15/12 : guide « indisponible », enregistré vide pour que la playlist soit complète.
        assertTrue(report.unavailable)
        assertEquals(0, store.state(p)?.programmeCount)
    }

    @Test
    fun nonXmltvBodySavesNothing() = runTest {
        prepareCatalog()
        assertFailsWith<XmltvException> { sync.refresh(p, xtreamResponding(EPG_CATALOG + ("xmltv" to """{"user_info":{"auth":0}}"""))) }
        assertNull(store.state(p))
    }

    @Test
    fun cancellingDuringParseStopsQuicklyAndSavesNothing() = runBlocking {
        prepareCatalog()
        val source = Path(cacheDir, "big-source.xml")
        SystemFileSystem.sink(source).buffered().use { sink ->
            sink.writeString("<tv>")
            for (i in 0 until 1_500_000) {
                val start = NOW - 5 * H + (i % 3_000) * 60
                sink.writeString(xmlProgramme("tf1.fr", "Programme $i", start, start + 60))
            }
            sink.writeString("</tv>")
        }
        val client = xtreamResponding(EPG_CATALOG + ("xmltv" to { File(source.toString()).inputStream().toByteReadChannel() }))
        val job = launch(Dispatchers.Default) { runCatching { sync.refresh(p, client) }.getOrNull() }
        delay(1_500) // téléchargement local terminé, analyse en cours
        val mark = TimeSource.Monotonic.markNow()
        job.cancelAndJoin()
        val stoppedIn = mark.elapsedNow().inWholeMilliseconds
        assertTrue(stoppedIn < 1_000, "arrêt en $stoppedIn ms")
        assertNull(store.state(p))
        assertEquals(0, t.count("SELECT COUNT(*) FROM Programme"))
    }
}
