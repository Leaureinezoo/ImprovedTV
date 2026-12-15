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

    /** Relecture finale : dernier épisode vu fini → « Épisode suivant S1 E2 » (plus de reprise d'un épisode plus ancien). */
    @Test
    fun finishedEpisodeOffersTheNextOne() = runTest {
        val p = app.loadedPlaylist()
        app.now = 100; c.userData.saveEpisodeProgress(p, 3002, EpisodeRef(30, 1, 2, "Chapitre 2", "mkv"), 20_000, 100_000)
        app.now = 200; c.userData.saveEpisodeProgress(p, 3001, EpisodeRef(30, 1, 1, "Chapitre 1", "mkv"), 100_000, 100_000)
        val ui = assertIs<SeriesUi.Loaded>(SeriesViewModel(c, lupin(p)).ui.first { it is SeriesUi.Loaded })
        assertEquals(null, ui.resume)
        assertEquals(3002L, ui.next?.id)
    }

    /** Relecture finale : le titre du lecteur reprend le nom nettoyé de la série (« FR| Lupin 4K » → « Lupin »). */
    @Test
    fun episodeTitleUsesCleanSeriesName() = runTest {
        app.bodies = app.bodies + ("get_series" to """[{"series_id":30,"name":"FR| Lupin 4K","category_id":"4","last_modified":"200"}]""")
        val p = app.loadedPlaylist()
        val vm = SeriesViewModel(c, lupin(p))
        vm.ui.first { it is SeriesUi.Loaded }
        assertEquals("Lupin · S1 E2", vm.nowPlaying(Episode(3002, 1, 2, "Chapitre 2", "mkv"), fromStart = true)!!.title)
    }

    /** Fiche de la série (mise en page B) : résumé du fournisseur et favori. */
    @Test
    fun seriesDetailsAndFavorite() = runTest {
        val withInfo = app.bodies.getValue("get_series_info").replaceFirst("{", """{"info":{"plot":"Assane Diop venge son père.","genre":"Policier"},""")
        app.bodies = app.bodies + ("get_series_info" to withInfo)
        val p = app.loadedPlaylist()
        val vm = SeriesViewModel(c, lupin(p))
        val ui = assertIs<SeriesUi.Loaded>(vm.ui.first { it is SeriesUi.Loaded })
        assertEquals("Assane Diop venge son père.", ui.details.plot)
        assertEquals(false, ui.favorite)
        vm.toggleFavorite()
        assertEquals(true, (vm.ui.first { (it as? SeriesUi.Loaded)?.favorite == true } as SeriesUi.Loaded).favorite)
    }
}
