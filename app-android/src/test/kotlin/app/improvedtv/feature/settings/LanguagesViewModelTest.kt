package app.improvedtv.feature.settings

import app.improvedtv.GUIDE
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LanguagesViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    /** Films : « AL PACINO » est pris pour de l'albanais et caché ; « Événements » n'a pas de langue reconnue. */
    private val app = TestApp(
        LIVE_CATALOG + ("xmltv" to GUIDE) +
            ("get_vod_categories" to """[{"category_id":"4","category_name":"AL PACINO"},{"category_id":"5","category_name":"FR | Films"}]"""),
    )
    private val c = app.container

    @Test
    fun showingAToSortCategoryMovesIt() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        assertEquals(listOf("Événements"), vm.toSort.first { it.isNotEmpty() }.map { it.view.name })
        vm.show(CatalogKind.LIVE, "3")
        vm.toSort.first { it.isEmpty() }
        val live = LiveViewModel(c)
        assertTrue(live.categories.first { it.isNotEmpty() }.any { it is LiveCategory.Normal && it.view.name == "Événements" })
    }

    @Test
    fun hiddenIncludesWronglyHiddenUppercaseNames() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        val hidden = vm.hidden.first { list -> list.any { it.view.name == "AL PACINO" } }
        assertEquals(CatalogKind.MOVIE, hidden.first { it.view.name == "AL PACINO" }.kind)
        vm.show(CatalogKind.MOVIE, "4")
        vm.hidden.first { list -> list.none { it.view.name == "AL PACINO" } }
    }

    @Test
    fun resetReturnsToAutomaticRule() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        vm.hide(CatalogKind.LIVE, "1")
        vm.hidden.first { list -> list.any { it.view.name == "FR | Généraliste" } }
        vm.reset(CatalogKind.LIVE, "1")
        vm.hidden.first { list -> list.none { it.view.name == "FR | Généraliste" } }
    }

    @Test
    fun liveListFollowsDecisionsMadeInSettings() = runTest {
        app.loadedPlaylist()
        val live = LiveViewModel(c)
        live.categories.first { it.isNotEmpty() }
        LanguagesViewModel(c).hide(CatalogKind.LIVE, "1")
        live.categories.first { list -> list.none { it is LiveCategory.Normal && it.view.id == "1" } }
    }

    @Test
    fun changingKeptLanguagesReloadsGuide() = runTest {
        app.loadedPlaylist()
        app.requests.clear()
        val vm = LanguagesViewModel(c)
        assertEquals(setOf("fr", "en", "us"), vm.kept.first { it.isNotEmpty() }) // États-Unis à part depuis le 15/12
        vm.setKept(setOf("fr", "en", "de"))
        vm.kept.first { "de" in it }
        withContext(Dispatchers.IO) { repeat(300) { if ("xmltv" in app.requests) return@withContext; Thread.sleep(10) } }
        assertTrue("xmltv" in app.requests)
        assertEquals(setOf("fr", "en", "de"), c.languages.keptLanguages())
    }

    /** Retour du Pixel (15/12) : l'écran ouvert pendant un rechargement ne se mettait pas à jour à la fin. */
    @Test
    fun listsRefreshWhenAReloadEnds() = runTest {
        val p = app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        vm.toSort.first { list -> list.any { it.view.name == "Événements" } }
        app.bodies = app.bodies + ("get_series_categories" to """[{"category_id":"9","category_name":"Documentaires"}]""")
        c.sync.refreshAll(p)
        vm.toSort.first { list -> list.any { it.view.name == "Documentaires" } }
    }

    /** Retour du Pixel (15/12) : « Tout remettre en automatique » efface les choix Montrer / Cacher. */
    @Test
    fun resetAllReturnsEveryCategoryToAutomatic() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        vm.toSort.first { it.isNotEmpty() }
        vm.show(CatalogKind.LIVE, "3")
        vm.toSort.first { it.isEmpty() }
        vm.resetAll()
        assertEquals(listOf("Événements"), vm.toSort.first { it.isNotEmpty() }.map { it.view.name })
    }
}
