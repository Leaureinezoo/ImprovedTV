package app.improvedtv.feature.vod

import app.improvedtv.GUIDE
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.VOD_CATALOG
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fiche d'un film (révision 1c du 15/12, mise en page B) : infos du fournisseur, reprise, favori. */
class MovieViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val vodInfo = """{"info":{"plot":"Philippe engage Driss.","genre":"Comédie","releasedate":"2011-11-02","duration_secs":6720,"rating":"8.5"}}"""
    private val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + VOD_CATALOG + ("get_vod_info" to vodInfo))
    private val c = app.container

    private suspend fun intouchables(p: Long): PosterRow {
        val item = c.catalogStore.itemsByIds(p, CatalogKind.MOVIE, listOf(21)).single()
        return PosterRow(item, DisplayName("Intouchables", null), null)
    }

    @Test
    fun loadsDetailsAndResume() = runTest {
        val p = app.loadedPlaylist()
        c.userData.saveMovieProgress(p, 21, 42_000, 100_000)
        val ui = MovieViewModel(c, intouchables(p)).ui.first { !it.loading }
        assertEquals("Philippe engage Driss.", ui.details?.plot)
        assertEquals(2011, ui.details?.year)
        assertEquals(112, ui.details?.durationMinutes)
        assertEquals(42_000, ui.resume?.positionMs)
        assertEquals(false, ui.favorite)
    }

    @Test
    fun detailsFailureStillPlays() = runTest {
        app.bodies = app.bodies + ("get_vod_info" to "<html/>")
        val p = app.loadedPlaylist()
        c.userData.saveMovieProgress(p, 21, 42_000, 100_000)
        val vm = MovieViewModel(c, intouchables(p))
        val ui = vm.ui.first { !it.loading }
        assertNull(ui.details)
        val playing = vm.nowPlaying(fromStart = false)!!
        assertTrue(playing.url.endsWith("/21.mp4"))
        assertEquals(42_000, playing.startPositionMs)
        assertEquals(0, vm.nowPlaying(fromStart = true)!!.startPositionMs)
    }

    @Test
    fun favoriteAddsFavoritesCategoryFirst() = runTest {
        val p = app.loadedPlaylist()
        val vm = MovieViewModel(c, intouchables(p))
        vm.ui.first { !it.loading }
        vm.toggleFavorite()
        assertEquals(true, vm.ui.first { it.favorite }.favorite)
        val films = VodViewModel(c, CatalogKind.MOVIE)
        assertEquals(VodCategory.Favorites, films.categories.first { it.firstOrNull() == VodCategory.Favorites }.first())
    }
}
