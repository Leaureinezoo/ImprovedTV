package app.improvedtv.feature.playlist

import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.xtream.XtreamServer
import androidx.lifecycle.viewModelScope
import app.improvedtv.core.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaylistsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val app = TestApp()
    private val c = app.container
    private val a = c.playlists.add("A", XtreamServer("http://a.tld"), "moi", "secret") // première : active
    private val b = c.playlists.add("B", XtreamServer("http://b.tld"), "moi", "secret")

    @Test
    fun deleteNeedsConfirmation() = runTest {
        val vm = PlaylistsViewModel(c)
        vm.playlists.first { it.size == 2 } // on ne supprime qu'une playlist affichée
        vm.requestDelete(b)
        assertEquals(b, vm.pendingDelete.value?.id)
        vm.cancelDelete()
        assertNull(vm.pendingDelete.value)
        assertEquals(listOf(a, b), c.playlistRepo.all().map { it.id })
    }

    @Test
    fun confirmedDeleteRemovesPlaylist() = runTest {
        val vm = PlaylistsViewModel(c)
        vm.playlists.first { it.size == 2 } // on ne supprime qu'une playlist affichée
        vm.requestDelete(b)
        vm.confirmDelete()
        vm.playlists.first { list -> list.map { it.id } == listOf(a) }
        assertEquals(listOf(a), c.playlistRepo.all().map { it.id })
    }

    @Test
    fun selectSwitchesActivePlaylist() = runTest {
        val vm = PlaylistsViewModel(c)
        vm.select(b)
        vm.playlists.first { list -> list.singleOrNull { it.isActive }?.id == b }
        assertEquals(b, c.playlistRepo.active()?.id)
    }

    /** Spec 1c : Réglages > Playlists permet de modifier une playlist — ici, ressaisir un mot de passe perdu ou changé. */
    @Test
    fun updatePasswordReplacesSecret() = runTest {
        val vm = PlaylistsViewModel(c)
        vm.updatePassword(b, "nouveau").join()
        assertEquals("nouveau", c.playlists.credentials(b)?.password)
    }

    /** Revue finale I3 : supprimer la playlist active en rend une autre active (sinon retour forcé au premier lancement). */
    @Test
    fun deletingActivePlaylistActivatesAnother() = runTest {
        val vm = PlaylistsViewModel(c)
        vm.playlists.first { it.size == 2 }
        vm.requestDelete(a)
        vm.confirmDelete()
        vm.playlists.first { list -> list.map { it.id } == listOf(b) && list.single().isActive }
        assertEquals(b, c.playlistRepo.active()?.id)
    }

    /** Revue finale I4 : une suppression confirmée aboutit même si l'on quitte l'écran pendant un rechargement. */
    @Test
    fun confirmedDeleteSurvivesLeavingScreen() = runTest {
        app.delayMs = 100
        c.appScope.launch { c.sync.refreshAll(a) } // rechargement en cours : la suppression attend son tour
        withContext(Dispatchers.IO) { repeat(200) { if (c.sync.state.value is SyncState.Running) return@withContext; Thread.sleep(5) } }
        val vm = PlaylistsViewModel(c)
        vm.playlists.first { it.size == 2 }
        vm.requestDelete(b)
        vm.confirmDelete()
        vm.viewModelScope.cancel() // l'utilisateur quitte l'écran
        withContext(Dispatchers.IO) { repeat(1_000) { if (c.playlistRepo.all().none { it.id == b }) return@withContext; Thread.sleep(10) } }
        assertEquals(listOf(a), c.playlistRepo.all().map { it.id })
    }
}
