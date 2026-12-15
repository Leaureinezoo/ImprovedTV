package app.improvedtv.feature.series

import app.improvedtv.GUIDE
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.VOD_CATALOG
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.model.Episode
import app.improvedtv.core.userdata.EpisodeRef
import app.improvedtv.loadedPlaylist
import app.improvedtv.player.PlayKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SeriesViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + VOD_CATALOG)
    private val c = app.container

    private suspend fun lupin(p: Long) = c.catalogStore.itemsByIds(p, CatalogKind.SERIES, listOf(30)).single()

    @Test
    fun loadedShowsResumeOfThisSeries() = runTest {
        val p = app.loadedPlaylist()
        c.userData.saveEpisodeProgress(p, 3002, EpisodeRef(30, 1, 2, "Chapitre 2", "mkv"), 20_000, 100_000)
        val vm = SeriesViewModel(c, lupin(p))
        val ui = assertIs<SeriesUi.Loaded>(vm.ui.first { it is SeriesUi.Loaded })
        assertEquals(listOf(1, 2), ui.seasons.map { it.first })
        assertEquals(3002L, ui.resume?.itemId)
        assertEquals(1, ui.selectedSeason)
        assertEquals(20_000, ui.progress.getValue(3002).positionMs)
    }

    @Test
    fun networkErrorGivesFailedThenRetry() = runTest {
        val p = app.loadedPlaylist()
        val good = app.bodies.getValue("get_series_info")
        app.bodies = app.bodies + ("get_series_info" to "<html/>")
        val vm = SeriesViewModel(c, lupin(p))
        val failed = assertIs<SeriesUi.Failed>(vm.ui.first { it is SeriesUi.Failed })
        assertTrue("secret" !in failed.message)
        app.bodies = app.bodies + ("get_series_info" to good)
        vm.retry()
        vm.ui.first { it is SeriesUi.Loaded }
    }

    @Test
    fun episodeUrlAndRef() = runTest {
        val p = app.loadedPlaylist()
        val vm = SeriesViewModel(c, lupin(p))
        vm.ui.first { it is SeriesUi.Loaded }
        val playing = vm.nowPlaying(Episode(3002, 1, 2, "Chapitre 2", "mkv"), fromStart = true)!!
        assertEquals("http://d.tld/series/moi/secret/3002.mkv", playing.url)
        assertEquals(PlayKind.EPISODE, playing.kind)
        assertEquals(EpisodeRef(30, 1, 2, "Chapitre 2", "mkv"), playing.episode)
        assertEquals(3101L, vm.nextAfter(3002)?.id)
    }
}
