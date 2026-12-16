package app.improvedtv.feature.playlist

import app.improvedtv.core.session.ManualLoad
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.GUIDE
import kotlin.test.assertNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import app.improvedtv.AUTH_ZERO
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.catalog.CatalogKind
import androidx.lifecycle.viewModelScope
import app.improvedtv.core.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AddPlaylistViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun AddPlaylistViewModel.fill() {
        onAddress("http://d.tld/get.php?username=moi&password=secret")
    }

    private suspend fun AddPlaylistViewModel.outcome() = status.first { it is AddStatus.Ready || it is AddStatus.Rejected }

    @Test
    fun rejectedCredentialsShowMessageAndSaveNothing() = runTest {
        val app = TestApp(LIVE_CATALOG + ("auth" to AUTH_ZERO))
        val vm = AddPlaylistViewModel(app.container).apply { fill() }
        vm.submit()
        assertEquals(AddStatus.Rejected("Identifiant ou mot de passe refusé."), vm.outcome())
        assertTrue(app.container.playlistRepo.all().isEmpty())
    }

    @Test
    fun incompleteFormIsRejectedWithoutNetwork() = runTest {
        val app = TestApp()
        val vm = AddPlaylistViewModel(app.container).apply { onAddress("d.tld") }
        vm.submit()
        assertEquals(AddStatus.Rejected("Identifiant manquant. Mot de passe manquant."), vm.status.value)
        assertTrue(app.requests.isEmpty())
    }

    /** Révision du 15/12 : l'ajout lance un chargement manuel bloquant des quatre étapes ; l'app attend la fin. */
    @Test
    fun successSavesPlaylistAndRunsABlockingLoadOfEveryStep() = runTest {
        val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE))
        val loads = java.util.Collections.synchronizedList(mutableListOf<ManualLoad?>())
        backgroundScope.launch(Dispatchers.Unconfined) { app.container.manualLoad.toList(loads) }
        val vm = AddPlaylistViewModel(app.container).apply { fill() }
        vm.submit()
        assertEquals(AddStatus.Ready, vm.outcome())
        withContext(Dispatchers.IO) { repeat(500) { if (app.container.manualLoad.value == null && loads.isNotEmpty()) return@withContext; Thread.sleep(10) } }
        val saved = app.container.playlistRepo.all().single()
        assertTrue(saved.isActive) // active une fois tout chargé
        assertEquals("d.tld", saved.name)
        assertTrue(loads.any { it?.playlistId == saved.id }, "aucun chargement bloquant : $loads")
        assertEquals(SyncStep.entries.toSet(), loads.first { it != null }!!.progress.keys)
        assertTrue("xmltv" in app.requests && "get_vod_streams" in app.requests && "get_series" in app.requests, "${app.requests}")
        assertNull(app.container.manualLoad.value)
    }

    /** Révision du 15/12 : un échec ne supprime plus la playlist ; l'écran de chargement propose Réessayer ou Playlists. */
    @Test
    fun liveFailureKeepsPlaylistAndTheLoadScreen() = runTest {
        val app = TestApp(LIVE_CATALOG + ("get_live_streams" to "<html/>"))
        val vm = AddPlaylistViewModel(app.container).apply { fill() }
        vm.submit()
        assertEquals(AddStatus.Ready, vm.outcome())
        val load = app.container.manualLoad.first { it?.failure != null }!!
        assertEquals(setOf(SyncStep.LIVE, SyncStep.GUIDE), load.failedSteps) // le guide attend le direct
        assertTrue("secret" !in load.failure.orEmpty())
        assertEquals(1, app.container.playlistRepo.all().size)
        // Relecture finale I3 : « Playlists » mène à l'écran Playlists, sans retour possible vers une playlist incomplète
        // (la première playlist enregistrée est active d'office, mais l'écran Playlists ne propose pas d'y revenir).
        app.container.leaveManualLoadToPlaylists()
        assertTrue(app.container.showPlaylists.value)
        kotlin.test.assertFalse(PlaylistsViewModel(app.container).canGoBack.first { true })
    }

    /** Relecture finale I3 : « Réessayer » réussi → la playlist devient active et l'app s'ouvre. */
    @Test
    fun retryAfterFailureActivatesThePlaylist() = runTest {
        val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE) + ("get_vod_streams" to "<html/>"))
        val vm = AddPlaylistViewModel(app.container).apply { fill() }
        vm.submit()
        vm.outcome()
        app.container.manualLoad.first { it?.failure != null }
        app.bodies = app.bodies - "get_vod_streams"
        app.container.retryManualLoad()!!.join()
        assertNull(app.container.manualLoad.value)
        assertTrue(app.container.playlistRepo.all().single().isActive)
        kotlin.test.assertFalse(app.container.showPlaylists.value)
    }

    /** Relecture finale C2 : après un ajout, le formulaire est vidé (mot de passe compris) et l'écran peut resservir. */
    @Test
    fun resetAfterReadyClearsTheForm() = runTest {
        val app = TestApp(LIVE_CATALOG + ("xmltv" to GUIDE))
        val vm = AddPlaylistViewModel(app.container).apply { fill() }
        vm.submit()
        assertEquals(AddStatus.Ready, vm.outcome())
        vm.reset()
        assertEquals(AddStatus.Editing, vm.status.value)
        assertEquals("", vm.form.value.password)
        assertEquals("", vm.form.value.address)
    }
}
