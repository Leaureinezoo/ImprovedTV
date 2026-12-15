package app.improvedtv.feature.search

import app.improvedtv.GUIDE
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.VOD_CATALOG
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Recherche regroupée (spec 1c) : chaînes, films, séries ; catégories montrées seulement. */
class SearchViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + VOD_CATALOG)
    private val c = app.container

    private suspend fun SearchViewModel.settled(query: String): SearchUi = ui.first { it.query == query && !it.searching }

    @Test
    fun typingGivesGroupedResults() = runTest {
        app.loadedPlaylist()
        val vm = SearchViewModel(c)
        vm.onQuery("lupin")
        val lupin = vm.settled("lupin")
        assertEquals(listOf("Lupin"), lupin.series.map { it.name.title })
        assertTrue(lupin.movies.isEmpty() && lupin.channels.isEmpty())
        vm.onQuery("tf1")
        val tf1 = vm.settled("tf1")
        assertEquals(listOf("TF1"), tf1.channels.map { it.name.title })
        assertTrue(tf1.movies.isEmpty() && tf1.series.isEmpty())
    }

    @Test
    fun hiddenCategoriesNotSearched() = runTest {
        app.loadedPlaylist()
        val vm = SearchViewModel(c)
        vm.onQuery("zdf") // catégorie allemande, langue non gardée
        assertTrue(vm.settled("zdf").noResults)
    }

    @Test
    fun clearingQueryClearsResults() = runTest {
        app.loadedPlaylist()
        val vm = SearchViewModel(c)
        vm.onQuery("lupin")
        vm.settled("lupin")
        vm.onQuery("")
        val cleared = vm.settled("")
        assertTrue(cleared.series.isEmpty() && cleared.movies.isEmpty() && cleared.channels.isEmpty())
        assertEquals(false, cleared.noResults) // pas de « Aucun résultat » sans recherche
    }

    @Test
    fun openingChannelSelectsItsCategory() = runTest {
        app.loadedPlaylist()
        val live = LiveViewModel(c)
        val toSort = live.categories.first { list -> list.any { it is LiveCategory.ToSort } }.first { it is LiveCategory.ToSort }
        live.select(toSort)
        live.selected.first { it is LiveCategory.ToSort }
        val vm = SearchViewModel(c)
        vm.onQuery("tf1")
        val hit = vm.settled("tf1").channels.single().hit
        val row = live.openFromSearch(hit)
        assertEquals(10L, row?.item?.id)
        val selected = live.selected.first { it is LiveCategory.Normal }
        assertEquals("FR | Généraliste", (selected as LiveCategory.Normal).view.name)
    }
}
