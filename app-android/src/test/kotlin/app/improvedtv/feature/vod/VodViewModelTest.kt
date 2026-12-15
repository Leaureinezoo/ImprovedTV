package app.improvedtv.feature.vod

import androidx.paging.PagingData
import androidx.paging.testing.asSnapshot
import app.improvedtv.GUIDE
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.VOD_CATALOG
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.userdata.EpisodeRef
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class VodViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + VOD_CATALOG)
    private val c = app.container

    private fun names(list: List<VodCategory>) = list.map {
        when (it) {
            VodCategory.Favorites -> "Favoris"
            VodCategory.Resume -> "Reprendre"
            VodCategory.Recent -> "Ajoutés récemment"
            is VodCategory.Normal -> it.view.name
            is VodCategory.ToSort -> "À trier (${it.count})"
        }
    }

    /** Paging rejoue d'abord l'ancienne liste après un changement de catégorie : on attend la bonne. */
    private suspend fun Flow<PagingData<PosterRow>>.until(predicate: (List<PosterRow>) -> Boolean): List<PosterRow> {
        repeat(100) {
            val rows = asSnapshot()
            if (predicate(rows)) return rows
            withContext(Dispatchers.IO) { Thread.sleep(20) }
        }
        return asSnapshot()
    }

    @Test
    fun categoriesInSpecOrder() = runTest {
        val p = app.loadedPlaylist()
        c.userData.saveMovieProgress(p, 21, 50_000, 100_000)
        val vm = VodViewModel(c, CatalogKind.MOVIE)
        assertEquals(listOf("Reprendre", "Ajoutés récemment", "FR | Films", "À trier (1)"), names(vm.categories.first { it.isNotEmpty() }))
    }

    @Test
    fun noResumeEntryWhenNothingStarted() = runTest {
        app.loadedPlaylist()
        val vm = VodViewModel(c, CatalogKind.MOVIE)
        assertEquals(listOf("Ajoutés récemment", "FR | Films", "À trier (1)"), names(vm.categories.first { it.isNotEmpty() }))
        assertEquals(VodCategory.Recent, vm.selected.first { it != null })
    }

    @Test
    fun recentShowsNewestFirst() = runTest {
        app.loadedPlaylist()
        val vm = VodViewModel(c, CatalogKind.MOVIE)
        vm.select(VodCategory.Recent)
        assertEquals(listOf(21L, 20L), vm.posters.until { it.size == 2 }.map { it.item.id }) // le film « à trier » n'y est pas
    }

    @Test
    fun resumeListsStartedMoviesWithProgress() = runTest {
        val p = app.loadedPlaylist()
        c.userData.saveMovieProgress(p, 21, 50_000, 100_000)
        val vm = VodViewModel(c, CatalogKind.MOVIE)
        vm.categories.first { VodCategory.Resume in it }
        vm.select(VodCategory.Resume)
        val rows = vm.posters.until { r -> r.map { it.item.id } == listOf(21L) }
        assertEquals(0.5f, rows.single().resume?.fraction)
    }

    @Test
    fun seriesResumeShowsSeriesOfLastEpisode() = runTest {
        val p = app.loadedPlaylist()
        c.userData.saveEpisodeProgress(p, 3002, EpisodeRef(30, 1, 2, "Chapitre 2", "mkv"), 10_000, 100_000)
        val vm = VodViewModel(c, CatalogKind.SERIES)
        vm.categories.first { VodCategory.Resume in it }
        vm.select(VodCategory.Resume)
        val row = vm.posters.until { r -> r.map { it.item.id } == listOf(30L) }.single()
        assertEquals(2, row.resume?.episode?.number)
    }

    @Test
    fun movieUrlAndResumePosition() = runTest {
        val p = app.loadedPlaylist()
        c.userData.saveMovieProgress(p, 21, 42_000, 100_000)
        val vm = VodViewModel(c, CatalogKind.MOVIE)
        vm.select(VodCategory.Recent)
        val row = vm.posters.until { r -> r.any { it.item.id == 21L } }.first { it.item.id == 21L }
        val playing = vm.nowPlayingMovie(row, fromStart = false)!!
        assertEquals("http://d.tld/movie/moi/secret/21.mp4", playing.url)
        assertEquals(42_000L, playing.startPositionMs)
    }

    @Test
    fun fromStartIgnoresResume() = runTest {
        val p = app.loadedPlaylist()
        c.userData.saveMovieProgress(p, 21, 42_000, 100_000)
        val vm = VodViewModel(c, CatalogKind.MOVIE)
        vm.select(VodCategory.Recent)
        val row = vm.posters.until { r -> r.any { it.item.id == 21L } }.first { it.item.id == 21L }
        assertEquals(0L, vm.nowPlayingMovie(row, fromStart = true)!!.startPositionMs)
    }

    @Test
    fun lastCategoryRestoredPerKind() = runTest {
        val p = app.loadedPlaylist()
        val first = VodViewModel(c, CatalogKind.MOVIE)
        val films = first.categories.first { it.isNotEmpty() }.first { it is VodCategory.Normal }
        first.select(films)
        withContext(Dispatchers.IO) {
            repeat(200) { if (c.db.languageQueries.getSetting("vod.lastCategory.MOVIE.$p").executeAsOneOrNull() != null) return@withContext; Thread.sleep(10) }
        }
        assertEquals("FR | Films", (VodViewModel(c, CatalogKind.MOVIE).selected.first { it != null } as VodCategory.Normal).view.name)
        assertEquals(VodCategory.Recent, VodViewModel(c, CatalogKind.SERIES).selected.first { it != null })
    }
}
