package app.improvedtv.feature.live

import androidx.paging.testing.asSnapshot
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TEST_NOW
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
    /**
     * Liste affichée une fois qu'elle reflète [predicate] : après un changement de catégorie ou une invalidation, Paging
     * rejoue d'abord l'ancienne liste en mémoire (l'écran, qui écoute en continu, reçoit la nouvelle juste après).
     */
    private suspend fun LiveViewModel.channelsUntil(predicate: (List<ChannelRow>) -> Boolean): List<ChannelRow> {
        repeat(100) {
            val rows = channels.asSnapshot()
            if (predicate(rows)) return rows
            withContext(Dispatchers.IO) { Thread.sleep(20) }
        }
        return channels.asSnapshot()
    }

    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp()
    private val c = app.container

    private fun names(categories: List<LiveCategory>) = categories.map {
        when (it) {
            LiveCategory.Favorites -> "Favoris"
            is LiveCategory.Normal -> it.view.name
        }
    }

    @Test
    fun favoritesFirstThenShown() = runTest {
        val p = app.loadedPlaylist()
        c.userData.setFavorite(p, CatalogKind.LIVE, 12, true)
        val vm = LiveViewModel(c)
        val categories = vm.categories.first { it.isNotEmpty() }
        assertEquals(listOf("Favoris", "FR | Généraliste"), names(categories)) // DE | Sport et « Événements » (sans langue) cachés
    }

    @Test
    fun noFavoritesEntryWhenEmpty() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        assertEquals(listOf("FR | Généraliste"), names(vm.categories.first { it.isNotEmpty() }))
    }

    @Test
    fun lastCategoryRestored() = runTest {
        val p = app.loadedPlaylist()
        c.userData.setFavorite(p, CatalogKind.LIVE, 12, true) // sans choix enregistré, « Favoris » serait proposé
        val first = LiveViewModel(c)
        val categories = first.categories.first { it.isNotEmpty() }
        first.select(LiveCategory.Favorites)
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
        val rows = vm.channelsUntil { r -> r.map { it.item.id } == listOf(12L) }
        assertEquals(listOf(12L), rows.map { it.item.id })
        assertTrue(rows.single().isFavorite)
        assertEquals(listOf(12L), c.userData.favorites(p, CatalogKind.LIVE))
    }

    /** Révision du 15/12 : une catégorie sans langue suit le réglage « Catégories sans langue ». */
    @Test
    fun noLanguageCategoryFollowsTheSetting() = runTest {
        app.loadedPlaylist()
        c.languages.setNoLanguageShown(true)
        c.notifyCatalogChanged()
        val vm = LiveViewModel(c)
        assertEquals(listOf("FR | Généraliste", "Événements"), names(vm.categories.first { list -> list.size == 2 }))
    }

    @Test
    fun zapGoesToNeighbourInSelectedCategory() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.selected.first { it is LiveCategory.Normal }
        assertEquals(12L, vm.zap(fromItemId = 10, forward = true)?.item?.id)
        assertEquals(12L, vm.zap(fromItemId = 10, forward = false)?.item?.id) // deux chaînes : la précédente de la première est la dernière
        assertEquals(DisplayName("France 2", "HD"), vm.zap(fromItemId = 10, forward = true)?.name)
    }

    @Test
    fun playbackUsesTsByDefaultWithCleanTitle() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.selected.first { it is LiveCategory.Normal }
        val row = vm.channels.asSnapshot().first()
        val playing = vm.nowPlaying(row)!!
        assertEquals("TF1", playing.title)
        assertEquals("http://d.tld/live/moi/secret/10.ts", playing.url)
    }

    @Test
    fun showingAHiddenCategoryManuallyShowsIt() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.categories.first { it.isNotEmpty() }
        vm.decide("3", visible = true)
        val categories = vm.categories.first { list -> list.size == 2 }
        assertEquals(listOf("FR | Généraliste", "Événements"), names(categories))
    }

    /** Fiche de la chaîne (télé) : programme en cours et suivant. */
    @Test
    fun sheetShowsNowAndNext() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.selected.first { it is LiveCategory.Normal }
        val tf1 = vm.channels.asSnapshot().first()
        val programme = vm.nowNext(tf1)
        assertEquals("Le JT", programme?.now?.title)
        assertEquals("Météo", programme?.next?.title)
    }

    /** Revue finale I8 : quand le programme se termine, la ligne « en ce moment » passe au suivant sans rechargement. */
    @Test
    fun nowLinesRefreshWhenProgrammeEnds() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.selected.first { it is LiveCategory.Normal }
        assertEquals("Le JT", vm.channels.asSnapshot().first().now?.title)
        app.now = app.now + 1_000 // le JT se termine 900 s après TEST_NOW
        vm.refreshNowLinesIfStale()
        assertEquals("Météo", vm.channelsUntil { it.firstOrNull()?.now?.title == "Météo" }.first().now?.title)
    }

    /** Revue finale I7 : le mot de passe n'est pas redéchiffré (Keystore) à chaque aperçu ou zap. */
    @Test
    fun secretReadOnceForSeveralPlays() = runTest {
        app.loadedPlaylist()
        val vm = LiveViewModel(c)
        vm.selected.first { it is LiveCategory.Normal }
        val row = vm.channels.asSnapshot().first()
        val before = app.secrets.reads
        repeat(3) { vm.nowPlaying(row) }
        assertEquals(1, app.secrets.reads - before)
    }
}
