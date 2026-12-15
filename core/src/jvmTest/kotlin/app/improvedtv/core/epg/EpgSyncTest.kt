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
        // Relecture finale (M8) : « indisponible », pas un échec (sinon « Réessayer » ne pourrait jamais aboutir).
        assertTrue(sync.refresh(p, guide(xmltv(xmlProgramme("zdf.de", "ZDF", T0, T0 + H)))).unavailable)
        assertEquals(listOf("20h", "21h"), titles())
    }

    /** Relecture finale (I1) : un fichier XMLTV vide (réponse 200 sans contenu) = guide indisponible. */
    @Test
    fun emptyFileIsUnavailable() = runTest {
        prepareCatalog()
        assertTrue(sync.refresh(p, guide("")).unavailable)
        assertTrue(sync.refresh(p, guide("  \n ")).unavailable)
        assertEquals(0, store.state(p)!!.programmeCount)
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

    private fun noStop(channel: String, title: String, start: Long) =
        """<programme start="${xmltvTime(start)}" channel="$channel"><title lang="fr">$title</title></programme>"""

    /** Phase 1c-2 : un programme sans heure de fin se termine au début du suivant sur la même chaîne. */
    @Test
    fun missingStopUsesNextProgrammeStart() = runTest {
        prepareCatalog()
        sync.refresh(p, guide(xmltv(noStop("tf1.fr", "JT", T0), xmlProgramme("tf1.fr", "Météo", T0 + 45 * 60, T0 + H))))
        val jt = store.programmes(p, "tf1.fr", T0 - H, T0 + 2 * H).first { it.title == "JT" }
        assertEquals(T0 + 45 * 60, jt.stopEpochSeconds)
    }

    @Test
    fun missingStopOnLastProgrammeIsOneHour() = runTest {
        prepareCatalog()
        sync.refresh(p, guide(xmltv(noStop("tf1.fr", "Film", T0))))
        assertEquals(T0 + H, store.programmes(p, "tf1.fr", T0 - H, T0 + 2 * H).single().stopEpochSeconds)
    }

    @Test
    fun duplicateProgrammeKeptOnce() = runTest {
        prepareCatalog()
        sync.refresh(p, guide(xmltv(xmlProgramme("tf1.fr", "20h", T0, T0 + H), xmlProgramme("tf1.fr", "20h", T0, T0 + H))))
        assertEquals(listOf("20h"), titles())
    }

    /** Phase 1c-2 : le titre suit les langues gardées (ici l'allemand seul), pas toujours le français. */
    @Test
    fun titleFollowsKeptLanguages() = runTest {
        settings.setKeptLanguages(setOf("de"))
        prepareCatalog()
        val both = """<programme start="${xmltvTime(T0)}" stop="${xmltvTime(T0 + H)}" channel="zdf.de"><title lang="de">Tagesschau</title><title lang="fr">Journal</title></programme>"""
        sync.refresh(p, guide(xmltv(both)))
        assertEquals("Tagesschau", store.programmes(p, "zdf.de", T0 - H, T0 + 2 * H).single().title)
    }
}
