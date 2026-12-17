package app.improvedtv.feature.remote

import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.core.xtream.XtreamServer
import app.improvedtv.feature.playlist.PlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Gestion à distance sur Android (tâche A1). */
class RemoteViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp()
    private val c = app.container

    @Test
    fun serviceNotOnlineIsExplained() = runTest {
        val vm = RemoteViewModel(c) // conteneur de test : adresse du service vide
        assertFalse(vm.state.first().configured)
        vm.enable()
        assertEquals("Le service de gestion à distance n'est pas encore en ligne.", vm.problem.first { it != null })
    }

    /** Régler le code d'une playlist dépose aussi la clé que la page déverrouillera avec ce code. */
    @Test
    fun protectingRemembersThePinForTheRemotePage() = runTest {
        val id = c.playlists.add("Enfants", XtreamServer("http://a.tld"), "moi", "secret")
        c.reloadPlaylists()
        PlaylistsViewModel(c).protect(id, ProtectionLevel.PARENTAL, "1234")
        withContext(Dispatchers.IO) {
            repeat(200) { if (c.db.languageQueries.getSetting("remote.pin.$id").executeAsOneOrNull().orEmpty().isNotEmpty()) return@withContext; Thread.sleep(10) }
        }
        assertTrue(c.db.languageQueries.getSetting("remote.pin.$id").executeAsOneOrNull().orEmpty().contains('|'))
    }
}
