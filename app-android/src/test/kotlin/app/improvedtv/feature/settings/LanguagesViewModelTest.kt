package app.improvedtv.feature.settings

import app.improvedtv.core.session.ManualLoad
import app.improvedtv.GUIDE
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.sync.SyncState
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.language.Visibility
import app.improvedtv.core.xtream.XtreamServer
import app.improvedtv.feature.live.LiveCategory
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Réglages > Langues refait (révision du 15/12) : langues sélectionnées, réglage des catégories sans langue, quatre
 * listes (montrées / cachées, automatiquement / manuellement), réinitialisation, guide rechargé en quittant.
 */
class LanguagesViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    /** Direct : FR | Généraliste (fr), DE | Sport (de), Événements (sans langue) ; films : AL PACINO (pris pour de l'albanais), FR | Films. */
    private val app = TestApp(
        LIVE_CATALOG + ("xmltv" to GUIDE) +
            ("get_vod_categories" to """[{"category_id":"4","category_name":"AL PACINO"},{"category_id":"5","category_name":"FR | Films"}]"""),
    )
    private val c = app.container

    private suspend fun LanguagesViewModel.names(list: CategoryList, kind: CatalogKind, query: String = "") =
        categories(list, kind, query).first().map { it.view.name }

    private suspend fun waitIdle() = withContext(Dispatchers.IO) {
        repeat(500) { if (c.manualLoad.value == null && c.sync.state.value !is SyncState.Running) return@withContext; Thread.sleep(10) }
    }

    @Test
    fun summaryCountsTheFourLists() = runTest {
        app.loadedPlaylist()
        val summary = LanguagesViewModel(c).summary.first { it.counts.isNotEmpty() }
        assertEquals(2, summary.counts[CategoryList.AUTO_SHOWN]) // FR | Généraliste, FR | Films
        assertEquals(3, summary.counts[CategoryList.AUTO_HIDDEN]) // DE | Sport, Événements, AL PACINO
        assertEquals(0, summary.counts[CategoryList.MANUAL_SHOWN] ?: 0)
        assertEquals(false, summary.noLanguageShown)
        assertEquals(listOf("Anglais", "États-Unis", "Français"), summary.keptLabels) // ordre alphabétique français
    }

    @Test
    fun hidingAnAutoShownCategoryMovesItToManualHidden() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        val entry = vm.categories(CategoryList.AUTO_SHOWN, CatalogKind.LIVE, "").first { it.isNotEmpty() }.single()
        vm.toggle(entry)
        vm.summary.first { it.counts[CategoryList.MANUAL_HIDDEN] == 1 }
        assertEquals(listOf("FR | Généraliste"), vm.names(CategoryList.MANUAL_HIDDEN, CatalogKind.LIVE))
        // le direct suit aussitôt
        val live = LiveViewModel(c)
        live.categories.first { list -> list.none { it is LiveCategory.Normal && it.view.id == "1" } }
    }

    @Test
    fun cancelReturnsToAutomatic() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        val pacino = vm.categories(CategoryList.AUTO_HIDDEN, CatalogKind.MOVIE, "").first { it.isNotEmpty() }.single()
        vm.toggle(pacino)
        vm.summary.first { it.counts[CategoryList.MANUAL_SHOWN] == 1 }
        val manual = vm.categories(CategoryList.MANUAL_SHOWN, CatalogKind.MOVIE, "").first().single()
        assertEquals(Visibility.HIDDEN, manual.automatic) // « serait cachée »
        vm.cancel(manual)
        vm.summary.first { (it.counts[CategoryList.MANUAL_SHOWN] ?: 0) == 0 }
        assertEquals(listOf("AL PACINO"), vm.names(CategoryList.AUTO_HIDDEN, CatalogKind.MOVIE))
    }

    @Test
    fun countriesAndLanguagesHaveReadableLabels() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        vm.summary.first { it.counts.isNotEmpty() }
        assertEquals("Français", vm.languageLabel("fr"))
        assertEquals("Afghanistan", vm.languageLabel("pays:afg"))
        assertEquals("Iran", vm.languageLabel("pays:ir"))
        assertEquals("Afrique", vm.languageLabel("pays:af"))
        assertNull(vm.languageLabel(null))
    }

    @Test
    fun searchFiltersTheList() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        vm.summary.first { it.counts.isNotEmpty() }
        assertEquals(listOf("DE | Sport"), vm.names(CategoryList.AUTO_HIDDEN, CatalogKind.LIVE, "sport"))
        assertEquals(listOf("Événements"), vm.names(CategoryList.AUTO_HIDDEN, CatalogKind.LIVE, "evene")) // sans accent
    }

    @Test
    fun noLanguageSettingAndCheckAll() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        vm.setNoLanguageShown(true)
        vm.summary.first { it.noLanguageShown }
        // Un rechargement commencé avant l'écriture peut montrer un instant l'ancien état : on attend le résultat.
        vm.categories(CategoryList.AUTO_SHOWN, CatalogKind.LIVE, "").first { list -> list.any { it.view.name == "Événements" } }
        vm.setAllKept(false)
        vm.summary.first { it.keptLabels.isEmpty() }
        vm.setAllKept(true)
        vm.summary.first { "Allemand" in it.keptLabels }
    }

    @Test
    fun clearManualChoicesAndResetToDefaults() = runTest {
        app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        val de = vm.categories(CategoryList.AUTO_HIDDEN, CatalogKind.LIVE, "sport").first { it.isNotEmpty() }.single()
        vm.toggle(de)
        vm.summary.first { it.counts[CategoryList.MANUAL_SHOWN] == 1 }
        vm.clearManualChoices()
        vm.summary.first { (it.counts[CategoryList.MANUAL_SHOWN] ?: 0) == 0 }
        vm.setKept(setOf("de"))
        vm.setNoLanguageShown(true)
        vm.resetToDefaults()
        val back = vm.summary.first { !it.noLanguageShown && it.keptLabels.size == 3 }
        assertEquals(listOf("Anglais", "États-Unis", "Français"), back.keptLabels)
    }

    /** Le guide ne garde que les chaînes montrées : en quittant l'écran, s'il a changé pour le direct, rechargement bloquant. */
    @Test
    fun leavingAfterALiveChangeRunsAGuideLoad() = runTest {
        app.loadedPlaylist()
        val loads = java.util.Collections.synchronizedList(mutableListOf<ManualLoad?>())
        backgroundScope.launch(Dispatchers.Unconfined) { c.manualLoad.collect { loads += it } }
        val vm = LanguagesViewModel(c)
        vm.summary.first { it.counts.isNotEmpty() }
        assertNull(vm.onLeave()) // rien n'a changé : pas de rechargement
        vm.setKept(setOf("fr", "en", "us", "de"))
        vm.summary.first { "Allemand" in it.keptLabels }
        vm.onLeave()?.join()
        waitIdle()
        assertTrue(loads.any { it?.progress?.keys == setOf(SyncStep.GUIDE) }, "pas de chargement du guide : $loads")
    }

    @Test
    fun leavingMarksOtherPlaylistsGuideStale() = runTest {
        app.loadedPlaylist()
        val other = c.playlists.add("Autre", XtreamServer("http://d.tld"), "moi", "secret")
        c.sync.refreshAll(other)
        assertTrue(c.epgStore.state(other)!!.syncedAtEpochSeconds!! > 0)
        val vm = LanguagesViewModel(c)
        vm.summary.first { it.counts.isNotEmpty() }
        vm.setKept(setOf("fr", "en", "us", "de"))
        vm.summary.first { "Allemand" in it.keptLabels }
        vm.onLeave()?.join()
        waitIdle()
        assertEquals(0L, c.epgStore.state(other)!!.syncedAtEpochSeconds)
    }

    /** Retour du Pixel (15/12) : l'écran ouvert pendant un rechargement se met à jour à la fin. */
    @Test
    fun listsRefreshWhenAReloadEnds() = runTest {
        val p = app.loadedPlaylist()
        val vm = LanguagesViewModel(c)
        vm.summary.first { it.counts.isNotEmpty() }
        app.bodies = app.bodies + ("get_series_categories" to """[{"category_id":"9","category_name":"Documentaires"}]""")
        c.sync.refreshAll(p)
        vm.categories(CategoryList.AUTO_HIDDEN, CatalogKind.SERIES, "").first { list -> list.any { it.view.name == "Documentaires" } }
    }
}
