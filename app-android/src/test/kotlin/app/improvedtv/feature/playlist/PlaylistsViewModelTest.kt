package app.improvedtv.feature.playlist

import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.xtream.XtreamServer
import kotlinx.coroutines.flow.first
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
}
