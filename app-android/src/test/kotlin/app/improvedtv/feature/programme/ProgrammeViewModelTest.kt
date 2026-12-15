package app.improvedtv.feature.programme

import app.improvedtv.GUIDE
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TEST_NOW
import app.improvedtv.TestApp
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Programme TV d'une chaîne (spec 1c) : 2 h avant à 24 h après, découpé par jour local ; guide court à défaut. */
class ProgrammeViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val paris = ZoneId.of("Europe/Paris")

    private fun prog(channel: String, title: String, start: Long, stop: Long): String {
        fun t(epoch: Long) = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC).format(Instant.ofEpochSecond(epoch)) + " +0000"
        return """<programme start="${t(start)}" stop="${t(stop)}" channel="$channel"><title>$title</title></programme>"""
    }

    private suspend fun channel(app: TestApp, id: Long): ChannelRow {
        val p = app.loadedPlaylist()
        val item = app.container.catalogStore.itemsByIds(p, CatalogKind.LIVE, listOf(id)).single()
        return ChannelRow(item, DisplayName(item.name, null), null, false)
    }

    private suspend fun ProgrammeViewModel.settled() = ui.first { it !is ProgrammeUi.Loading }

    private fun titles(ui: ProgrammeUi) = (ui as ProgrammeUi.Loaded).days.map { day -> day.label to day.programmes.map { it.title } }

    @Test
    fun programmesOfTheDayWithCurrentMarked() = runTest {
        val app = TestApp()
        val ui = ProgrammeViewModel(app.container, channel(app, 10), paris).settled() as ProgrammeUi.Loaded
        assertEquals(ProgrammeSource.GUIDE, ui.source)
        assertEquals(listOf("Aujourd'hui" to listOf("Le JT", "Météo")), titles(ui))
        assertEquals(TEST_NOW - 1800, ui.nowId?.second) // « Le JT » est en cours
    }

    @Test
    fun splitByDayInLocalTime() = runTest {
        // TEST_NOW = 20:30 à Paris (19:30 UTC). « Nuit » commence à 00:30 à Paris, mais 23:30 UTC.
        val guide = "<tv>" +
            prog("tf1.fr", "Trop tôt", TEST_NOW - 4 * 3600, TEST_NOW - 3 * 3600) +
            prog("tf1.fr", "Soirée", TEST_NOW - 600, TEST_NOW + 3600) +
            prog("tf1.fr", "Nuit", TEST_NOW + 4 * 3600, TEST_NOW + 5 * 3600) +
            prog("tf1.fr", "Trop tard", TEST_NOW + 25 * 3600, TEST_NOW + 26 * 3600) + "</tv>"
        val app = TestApp(LIVE_CATALOG + ("xmltv" to guide))
        val row = channel(app, 10)
        assertEquals(listOf("Aujourd'hui" to listOf("Soirée"), "Demain" to listOf("Nuit")), titles(ProgrammeViewModel(app.container, row, paris).settled()))
        assertEquals(listOf("Aujourd'hui" to listOf("Soirée", "Nuit")), titles(ProgrammeViewModel(app.container, row, ZoneOffset.UTC).settled()))
    }

    @Test
    fun emptyGuideFallsBackToShortEpg() = runTest {
        fun b64(text: String) = Base64.getEncoder().encodeToString(text.toByteArray())
        val shortEpg = """{"epg_listings":[{"title":"${b64("Journal")}","start_timestamp":"${TEST_NOW - 600}","stop_timestamp":"${TEST_NOW + 1200}"}]}"""
        val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + ("get_short_epg" to shortEpg))
        val ui = ProgrammeViewModel(app.container, channel(app, 12), paris).settled() as ProgrammeUi.Loaded // France 2 : rien au guide
        assertEquals(ProgrammeSource.SHORT_EPG, ui.source)
        assertEquals(listOf("Aujourd'hui" to listOf("Journal")), titles(ui))
        assertNotNull(ui.nowId)
    }

    /** Relecture finale : deux programmes au même horaire (guide court, ancien guide) faisaient planter la liste. */
    @Test
    fun duplicateProgrammesKeptOnce() = runTest {
        fun b64(text: String) = Base64.getEncoder().encodeToString(text.toByteArray())
        val entry = """{"title":"${b64("Journal")}","start_timestamp":"${TEST_NOW - 600}","stop_timestamp":"${TEST_NOW + 1200}"}"""
        val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + ("get_short_epg" to """{"epg_listings":[$entry,$entry]}"""))
        val ui = ProgrammeViewModel(app.container, channel(app, 12), paris).settled()
        assertEquals(listOf("Aujourd'hui" to listOf("Journal")), titles(ui))
    }

    @Test
    fun noGuideShowsMessage() = runTest {
        val app = TestApp() // « Match du soir » : pas d'epg_channel_id ; get_short_epg répond n'importe quoi
        assertEquals(ProgrammeUi.Empty("Pas de programme disponible pour cette chaîne."), ProgrammeViewModel(app.container, channel(app, 13), paris).settled())
    }
}
