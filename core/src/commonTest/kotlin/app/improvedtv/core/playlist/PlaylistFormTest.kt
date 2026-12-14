package app.improvedtv.core.playlist

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaylistFormTest {
    private val empty = PlaylistFormState()

    @Test
    fun pastingPlaylistUrlFillsFields() {
        val s = PlaylistForm.onAddressPasted(empty, "http://d.tld/get.php?username=u&password=p&type=m3u_plus")
        assertEquals("u", s.username)
        assertEquals("p", s.password)
        assertEquals("d.tld", s.name)
        assertEquals("http://d.tld", s.address) // le mot de passe ne reste pas affiché en clair dans le champ adresse
    }

    @Test
    fun pastingKeepsANameAlreadyTyped() =
        assertEquals("Maison", PlaylistForm.onAddressPasted(empty.copy(name = "Maison"), "http://d.tld/get.php?username=u&password=p").name)

    @Test
    fun plainServerAddressIsKeptAsTyped() =
        assertEquals("d.tld:8080", PlaylistForm.onAddressPasted(empty, "d.tld:8080").address)

    @Test
    fun problemPerField() =
        assertEquals("Identifiant manquant. Mot de passe manquant.", PlaylistForm.problem(PlaylistFormState("A", "http://d.tld", "", "")))

    @Test
    fun unreadableAddressDoesNotEchoIt() =
        assertEquals("Adresse illisible.", PlaylistForm.problem(PlaylistFormState("A", "ftp://x?password=secret", "u", "p")))

    @Test
    fun completeFormHasNoProblem() = assertNull(PlaylistForm.problem(PlaylistFormState("", "d.tld", "u", "p")))
}
