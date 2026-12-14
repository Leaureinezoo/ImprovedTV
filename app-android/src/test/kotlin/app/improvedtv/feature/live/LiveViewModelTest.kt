package app.improvedtv.feature.live

import androidx.paging.testing.asSnapshot
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp()
    private val c = app.container

    private fun names(categories: List<LiveCategory>) = categories.map {
        when (it) {
            LiveCategory.Favorites -> "Favoris"
            is LiveCategory.Normal -> it.view.name
            is LiveCategory.ToSort -> "À trier (${it.count})"
        }
    }

    @Test
    fun favoritesFirstThenShownThenToSort() = runTest {
        val p = app.loadedPlaylist()
        c.userData.setFavorite(p, CatalogKind.LIVE, 12, true)
        val vm = LiveViewModel(c)
        val categories = vm.categories.first { it.isNotEmpty() }
        assertEquals(listOf("Favoris", "FR | Généraliste", "À trier (1)"), names(categories)) // DE | Sport caché
    }

    @Test
    fun noFavoritesEntryWhenEmpty() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        assertEquals(listOf("FR | Généraliste", "À trier (1)"), names(vm.categories.first { it.isNotEmpty() }))
    }

    @Test
    fun lastCategoryRestored() = runTest {
        val p = app.loadedPlaylist()
        c.userData.setFavorite(p, CatalogKind.LIVE, 12, true) // sans choix enregistré, « Favoris » serait proposé
        val first = LiveViewModel(c)
        val categories = first.categories.first { it.isNotEmpty() }
        first.select(LiveCategory.ToSort(1))
        first.select(categories.first { it is LiveCategory.Normal })
        withContext(Dispatchers.IO) {
            repeat(200) { if (c.db.languageQueries.getSetting("live.lastCategory.$p").executeAsOneOrNull() == "category:1") return@withContext; Thread.sleep(10) }
        }
        val second = LiveViewModel(c)
        assertEquals("FR | Généraliste", (second.selected.first { it != null } as LiveCategory.Normal).view.name)
    }

    @Test
    fun rowsHaveCleanNameAndNowProgramme() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.selected.first { it is LiveCategory.Normal }
        val rows = vm.channels.asSnapshot()
        assertEquals(listOf(DisplayName("TF1", "FHD"), DisplayName("France 2", "HD")), rows.map { it.name })
        assertEquals("Le JT", rows.first().now?.title)
    }

    @Test
    fun favoritesCategoryListsFavoriteChannels() = runTest {
        val p = app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.categories.first { it.isNotEmpty() }
        vm.toggleFavorite(12)
        vm.categories.first { LiveCategory.Favorites in it }
        vm.select(LiveCategory.Favorites)
        val rows = vm.channels.asSnapshot()
        assertEquals(listOf(12L), rows.map { it.item.id })
        assertTrue(rows.single().isFavorite)
        assertEquals(listOf(12L), c.userData.favorites(p, CatalogKind.LIVE))
    }

    @Test
    fun toSortCategoriesListedSeparately() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        assertEquals(listOf("Événements"), vm.toSortCategories.first { it.isNotEmpty() }.map { it.name })
    }
}
