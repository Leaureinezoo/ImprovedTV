package app.improvedtv.core.playlist

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CategoryRow
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.catalog.items
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.ProgrammeRow
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.secret.SecretStore
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.XtreamServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaylistServiceTest {
    private val t = TestDatabase()
    private val secrets = InMemorySecretStore()
    private val store = CatalogStore(t.db)
    private val userData = UserDataStore(t.db) { 1L }
    private val epg = EpgStore(t.db)
    private val service = PlaylistService(PlaylistRepository(t.db), secrets, store, userData, epg)
    private val srv = XtreamServer("http://d.tld")

    private fun fillCatalog(playlistId: Long) {
        val g = store.beginGeneration(playlistId, CatalogKind.LIVE)
        store.insertCategories(playlistId, CatalogKind.LIVE, g, listOf(CategoryRow("c", "FR | Infos", 0, "fr")))
        store.insertItems(playlistId, CatalogKind.LIVE, g, items(3))
        store.commitGeneration(playlistId, CatalogKind.LIVE, g, 1, 3)
    }

    @Test
    fun credentialsRoundTrip() {
        val id = service.add("A", srv, "u", "secret")
        assertEquals(XtreamCredentials(srv, "u", "secret"), service.credentials(id))
    }

    @Test
    fun passwordNeverInDatabase() {
        service.add("A", srv, "u", "s3cr3t-unique")
        assertEquals(0, t.count("SELECT COUNT(*) FROM Playlist WHERE name || server_url || username LIKE '%s3cr3t-unique%'"))
        assertEquals(0, t.count("SELECT COUNT(*) FROM sqlite_master WHERE sql LIKE '%password%'"))
    }

    @Test
    fun deleteRemovesSecretCatalogAndUserData() {
        val id = service.add("A", srv, "u", "p")
        fillCatalog(id)
        userData.setFavorite(id, CatalogKind.LIVE, 1, true)
        service.delete(id)
        assertNull(secrets.get("playlist.$id.password"))
        assertNull(store.state(id, CatalogKind.LIVE))
        assertTrue(userData.favorites(id, CatalogKind.LIVE).isEmpty())
        assertNull(service.credentials(id))
    }

    @Test
    fun missingSecretGivesNullCredentials() {
        val id = service.add("A", srv, "u", "p")
        secrets.remove("playlist.$id.password")
        assertNull(service.credentials(id))
    }

    @Test
    fun updatePassword() {
        val id = service.add("A", srv, "u", "old")
        service.updatePassword(id, "new")
        assertEquals("new", service.credentials(id)!!.password)
    }

    @Test
    fun deleteRemovesGuideToo() {
        val id = service.add("A", srv, "u", "p")
        val g = epg.beginGeneration(id)
        epg.insertProgrammes(id, g, listOf(ProgrammeRow("tf1.fr", 0, 3_600, "JT", null, null, null)))
        epg.commitGeneration(id, g, 1, 1)
        service.delete(id)
        assertNull(epg.state(id))
        assertEquals(0, t.count("SELECT COUNT(*) FROM Programme"))
    }

    /** Phase 1c : si le trousseau refuse le mot de passe, aucune playlist inutilisable ne reste enregistrée. */
    @Test
    fun addRollsBackWhenSecretFails() {
        val failing = object : SecretStore {
            override fun put(key: String, value: String) = throw IllegalStateException("trousseau")
            override fun get(key: String): String? = null
            override fun remove(key: String) {}
        }
        val s = PlaylistService(PlaylistRepository(t.db), failing, store, userData, epg)
        assertFailsWith<IllegalStateException> { s.add("A", srv, "u", "p") }
        assertTrue(PlaylistRepository(t.db).all().isEmpty())
    }
}
