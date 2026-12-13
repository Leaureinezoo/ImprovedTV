package app.improvedtv.core.epg

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.catalog.xtreamResponding
import app.improvedtv.core.language.LanguageSettings
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

/**
 * Guide d'un million de programmes (2 000 chaînes × 500), servi en flux depuis un fichier, sous un tas de test
 * de 320 Mo. Seules 300 chaînes sont montrées (catégorie FR), les 1 700 autres sont en allemand.
 */
class LargeEpgSyncMemoryTest {
    private val channels = 2_000
    private val shownChannels = 300
    private val perChannel = 500
    private val step = 600L // programmes de 10 minutes
    private val base = NOW - 24 * H

    @Test
    fun millionProgrammeGuideSyncsWithinMemoryBudget() = runTest(timeout = 10.minutes) {
        val dir = Path(SystemTemporaryDirectory, "epg-large-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
        val source = Path(dir, "source.xml")
        try {
            SystemFileSystem.sink(source).buffered().use { sink ->
                sink.writeString("<tv>")
                for (c in 0 until channels) for (i in 0 until perChannel) {
                    val start = base + i * step
                    sink.writeString(xmlProgramme("c$c.fr", "Programme $i de la chaîne $c", start, start + step))
                }
                sink.writeString("</tv>")
            }
            val categories = """[{"category_id":"fr","category_name":"FR | A"},{"category_id":"de","category_name":"DE | B"}]"""
            val streams = (0 until channels).joinToString(",", "[", "]") { c ->
                """{"stream_id":$c,"name":"Chaîne $c","category_id":"${if (c < shownChannels) "fr" else "de"}","epg_channel_id":"c$c.fr"}"""
            }
            val t = TestDatabase()
            val settings = LanguageSettings(t.db)
            val catalog = mapOf("get_live_categories" to categories, "get_live_streams" to streams)
            CatalogSync(CatalogStore(t.db), settings) { NOW }.refresh(1, xtreamResponding(catalog), setOf(CatalogKind.LIVE))

            val client = xtreamResponding(catalog + ("xmltv" to { File(source.toString()).inputStream().toByteReadChannel() }))
            val report = EpgSync(t.db, EpgStore(t.db), settings, dir, { NOW }).refresh(1, client)

            val expectedPerChannel = (0 until perChannel).count { i ->
                val start = base + i * step
                start + step > NOW - EpgSync.PAST_SECONDS && start < NOW + EpgSync.FUTURE_SECONDS
            }
            assertEquals(shownChannels * expectedPerChannel, report.programmeCount)
            println("LargeEpgSyncMemoryTest : ${report.programmeCount} programmes gardés en ${report.durationMs} ms")
        } finally {
            SystemFileSystem.list(dir).forEach { SystemFileSystem.delete(it) }
            SystemFileSystem.delete(dir)
        }
    }
}
