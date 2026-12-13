package app.improvedtv.core.epg

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.catalog.xtreamResponding
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.xtream.XtreamException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EpgSyncTest {
    private val t = TestDatabase()
    private val settings = LanguageSettings(t.db)
    private val store = EpgStore(t.db)
    private val cacheDir = Path(SystemTemporaryDirectory, "epg-cache-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val sync = EpgSync(t.db, store, settings, cacheDir, { NOW })
    private val p = 1L

    private suspend fun prepareCatalog() {
        CatalogSync(CatalogStore(t.db), settings) { NOW }.refresh(p, xtreamResponding(EPG_CATALOG), setOf(CatalogKind.LIVE))
    }

    private fun guide(xml: String, delayMs: Long = 0) = xtreamResponding(EPG_CATALOG + ("xmltv" to xml), delayMs)

    private fun titles() = store.programmes(p, "tf1.fr", T0 - 24 * H, T0 + 96 * H).map { it.title }

    private fun cacheFiles() = SystemFileSystem.list(cacheDir).map { it.name }

    @AfterTest
    fun cleanup() {
        SystemFileSystem.list(cacheDir).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(cacheDir)
    }

    @Test
    fun storesOnlyShownChannelsWithinWindow() = runTest {
        prepareCatalog()
        val report = sync.refresh(p, guide(EVENING))
        assertEquals(listOf("20h", "21h"), titles())
        assertTrue(store.programmes(p, "zdf.de", T0 - 24 * H, T0 + 96 * H).isEmpty())
        assertEquals(2, report.programmeCount)
        assertEquals(NOW, store.state(p)!!.syncedAtEpochSeconds)
    }

    @Test
    fun channelIdCaseAndSpacesMatch() = runTest {
        prepareCatalog()
        sync.refresh(p, guide(xmltv(xmlProgramme(" TF1.FR ", "20h", T0, T0 + H))))
        assertEquals(listOf("20h"), titles())
    }

    @Test
    fun truncatedGuideKeepsPreviousGuide() = runTest {
        prepareCatalog()
        sync.refresh(p, guide(EVENING))
        assertFailsWith<XmltvException> { sync.refresh(p, guide(EVENING.dropLast(40))) }
        assertEquals(listOf("20h", "21h"), titles())
        assertEquals(2, store.state(p)!!.programmeCount)
    }

    @Test
    fun emptyGuideKeepsPreviousGuide() = runTest {
        prepareCatalog()
        sync.refresh(p, guide(EVENING))
        assertFailsWith<XtreamException> { sync.refresh(p, guide(xmltv(xmlProgramme("zdf.de", "ZDF", T0, T0 + H)))) }
        assertEquals(listOf("20h", "21h"), titles())
    }

    @Test
    fun temporaryFileAlwaysDeleted() = runTest {
        prepareCatalog()
        sync.refresh(p, guide(EVENING))
        assertTrue(cacheFiles().none { it.startsWith("xmltv-") })
        assertFailsWith<XmltvException> { sync.refresh(p, guide("<tv><programme")) }
        assertTrue(cacheFiles().none { it.startsWith("xmltv-") })
    }

    @Test
    fun concurrentRefreshesDoNotDuplicate() = runTest {
        prepareCatalog()
        coroutineScope {
            listOf(async { sync.refresh(p, guide(EVENING, delayMs = 200)) }, async { sync.refresh(p, guide(EVENING, delayMs = 200)) }).awaitAll()
        }
        assertEquals(listOf("20h", "21h"), titles())
        assertEquals(2, t.count("SELECT COUNT(*) FROM Programme"))
    }
}
