package app.improvedtv.feature.playlist

import app.improvedtv.core.session.EditResult
import app.improvedtv.core.session.PlaylistEdit
import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.AUTH_ZERO
import app.improvedtv.core.sync.SyncStep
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
    fun openSwitchesActivePlaylist() = runTest {
        val vm = PlaylistsViewModel(c)
        vm.open(b)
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
        c.sync.refreshAll(b) // complète : elle peut devenir active
        c.reloadPlaylists()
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

    // --- Révision du 15/12 (Pixel) : modifier nom, adresse, identifiant, mot de passe.

    private fun edit(name: String = "A", address: String = "http://a.tld", username: String = "moi", password: String = "") =
        PlaylistEdit(name, address, username, password)

    @Test
    fun renameKeepsTheCatalogueAndAsksNothing() = runTest {
        c.sync.refreshAll(a)
        app.requests.clear()
        val result = PlaylistsViewModel(c).save(a, edit(name = "Salon"))
        assertEquals(EditResult.Saved, result)
        assertEquals("Salon", c.playlistRepo.all().first { it.id == a }.name)
        assertEquals(emptyList(), app.requests.toList()) // ni vérification du compte ni rechargement
        assertNull(c.manualLoad.value)
    }

    @Test
    fun changingTheAccountChecksItThenReloadsEverything() = runTest {
        c.sync.refreshAll(a)
        val seen = loadsSeen()
        val result = PlaylistsViewModel(c).save(a, edit(address = "http://autre.tld", username = "toi", password = "neuf"))
        assertEquals(EditResult.Saved, result)
        val creds = c.playlists.credentials(a)!!
        assertEquals(XtreamServer("http://autre.tld"), creds.server)
        assertEquals("toi", creds.username)
        assertEquals("neuf", creds.password)
        waitIdle()
        kotlin.test.assertTrue(seen.any { it?.playlistId == a && it.progress.keys == SyncStep.entries.toSet() }, "pas de rechargement complet : $seen")
    }

    @Test
    fun refusedAccountChangesNothing() = runTest {
        app.bodies = app.bodies + ("auth" to AUTH_ZERO)
        val result = PlaylistsViewModel(c).save(a, edit(username = "toi"))
        assertEquals(EditResult.Rejected("Identifiant ou mot de passe refusé."), result)
        assertEquals("moi", c.playlistRepo.all().first { it.id == a }.username)
    }

    @Test
    fun blankNameOrBadAddressIsRejected() = runTest {
        val vm = PlaylistsViewModel(c)
        assertEquals(EditResult.Rejected("Donne un nom à la playlist."), vm.save(a, edit(name = "  ")))
        kotlin.test.assertTrue(vm.save(a, edit(address = "")) is EditResult.Rejected)
        assertEquals("A", c.playlistRepo.all().first { it.id == a }.name)
    }

    // --- Révision du 15/12 : écran Playlists central.

    private suspend fun kotlinx.coroutines.test.TestScope.loadsSeen(): MutableList<app.improvedtv.core.session.ManualLoad?> {
        val seen = java.util.Collections.synchronizedList(mutableListOf<app.improvedtv.core.session.ManualLoad?>())
        backgroundScope.launch(Dispatchers.Unconfined) { c.manualLoad.collect { seen += it } }
        return seen
    }

    private suspend fun waitIdle() = withContext(Dispatchers.IO) {
        repeat(500) { if (c.manualLoad.value == null && c.sync.state.value !is SyncState.Running) return@withContext; Thread.sleep(10) }
    }

    @Test
    fun emptyHubOffersAdd() = runTest {
        val empty = TestApp().container
        empty.reloadPlaylists()
        assertEquals(emptyList(), PlaylistsViewModel(empty).rows.first())
    }

    @Test
    fun openCompleteFreshPlaylistOpensAtOnce() = runTest {
        c.sync.refreshAll(b)
        c.reloadPlaylists()
        val seen = loadsSeen()
        PlaylistsViewModel(c).open(b)
        c.playlistsState.first { list -> list?.firstOrNull { it.isActive }?.id == b }
        waitIdle()
        kotlin.test.assertTrue(seen.none { it != null }, "chargement bloquant inattendu : $seen")
    }

    /** Relecture finale I3 : une playlist incomplète ne devient active qu'une fois chargée en entier. */
    @Test
    fun openIncompleteFailingPlaylistKeepsThePreviousActive() = runTest {
        c.sync.refreshAll(a)
        c.reloadPlaylists()
        app.bodies = app.bodies + ("get_series" to "<html/>")
        PlaylistsViewModel(c).open(b).join()
        c.manualLoad.first { it?.failure != null }
        assertEquals(a, c.playlistRepo.active()?.id)
    }

    /** Relecture finale I3 : la flèche de retour de l'écran Playlists suppose une playlist active complète. */
    @Test
    fun backNeedsACompleteActivePlaylist() = runTest {
        val vm = PlaylistsViewModel(c)
        c.reloadPlaylists()
        kotlin.test.assertFalse(vm.canGoBack.first { true }) // A active mais jamais chargée
        c.sync.refreshAll(a)
        c.reloadPlaylists()
        vm.canGoBack.first { it }
    }

    /** Relecture finale I3 : supprimer l'active ne rend active la suivante que si elle est complète. */
    @Test
    fun deletingActiveDoesNotActivateAnIncompletePlaylist() = runTest {
        c.sync.refreshAll(a)
        c.reloadPlaylists()
        val vm = PlaylistsViewModel(c)
        vm.playlists.first { it.size == 2 }
        vm.requestDelete(a)
        vm.confirmDelete()
        vm.playlists.first { list -> list.map { it.id } == listOf(b) }
        assertNull(c.playlistRepo.active())
    }

    @Test
    fun openIncompletePlaylistRunsManualLoad() = runTest {
        val seen = loadsSeen()
        PlaylistsViewModel(c).open(b) // jamais chargée
        c.playlistsState.first { list -> list?.firstOrNull { it.isActive }?.id == b }
        waitIdle()
        kotlin.test.assertTrue(seen.any { it?.playlistId == b }, "pas de chargement bloquant : $seen")
        kotlin.test.assertTrue(c.sync.isComplete(b))
    }

    /** Review Focus 1 : app tuée en plein chargement → au lancement suivant, chargement bloquant, pas d'app à moitié vide. */
    @Test
    fun startupWithIncompleteActivePlaylistRunsManualLoad() = runTest {
        c.reloadPlaylists()
        val seen = loadsSeen()
        c.startup().join()
        waitIdle()
        kotlin.test.assertTrue(seen.any { it?.playlistId == a }, "pas de chargement bloquant : $seen")
        kotlin.test.assertTrue(c.sync.isComplete(a))
    }

    @Test
    fun statusLineSaysWhatHappened() = runTest {
        app.bodies = app.bodies + ("get_vod_streams" to "<html/>")
        c.sync.refreshAll(a)
        c.reloadPlaylists()
        val rows = PlaylistsViewModel(c).rows.first { list -> list.size == 2 && list.first { it.id == a }.status.startsWith("Chargement incomplet") }
        val rowA = rows.first { it.id == a }
        kotlin.test.assertTrue("films" in rowA.status, rowA.status)
        kotlin.test.assertTrue(rowA.incomplete)
        assertEquals("Jamais chargée", rows.first { it.id == b }.status)
    }
}
