package app.improvedtv.feature.playlist

import app.improvedtv.core.sync.SyncStep
import app.improvedtv.GUIDE
import kotlin.test.assertNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import app.improvedtv.ManualLoad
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
        val saved = app.container.playlistRepo.all().single()
        assertTrue(saved.isActive)
        assertEquals("d.tld", saved.name)
        withContext(Dispatchers.IO) { repeat(500) { if (app.container.manualLoad.value == null && loads.isNotEmpty()) return@withContext; Thread.sleep(10) } }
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
        assertEquals(setOf(SyncStep.LIVE), load.failedSteps)
        assertTrue("secret" !in load.failure.orEmpty())
        assertEquals(1, app.container.playlistRepo.all().size)
    }
}
