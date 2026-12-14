package app.improvedtv.feature.playlist

import app.improvedtv.AUTH_ZERO
import app.improvedtv.LIVE_CATALOG
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.catalog.CatalogKind
import kotlinx.coroutines.flow.first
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

    @Test
    fun successSavesPlaylistAndBecomesReadyWhenLiveLoaded() = runTest {
        val app = TestApp()
        val vm = AddPlaylistViewModel(app.container).apply { fill() }
        vm.submit()
        assertEquals(AddStatus.Ready, vm.outcome())
        val saved = app.container.playlistRepo.all().single()
        assertTrue(saved.isActive)
        assertEquals("d.tld", saved.name)
        assertNotNull(app.container.catalogStore.state(saved.id, CatalogKind.LIVE))
        assertEquals(listOf(saved), app.container.playlistsState.value)
    }

    @Test
    fun liveFailureRemovesPlaylistAndShowsReason() = runTest {
        val app = TestApp(LIVE_CATALOG + ("get_live_streams" to "<html/>"))
        val vm = AddPlaylistViewModel(app.container).apply { fill() }
        vm.submit()
        val rejected = vm.outcome()
        assertTrue(rejected is AddStatus.Rejected && "secret" !in rejected.message, "$rejected")
        assertTrue(app.container.playlistRepo.all().isEmpty())
    }
}
