package app.improvedtv.core.playlist

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.xtream.XtreamServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PlaylistRepositoryTest {
    private val repo = PlaylistRepository(
        ImprovedTVDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ImprovedTVDatabase.Schema.create(it) }),
    )
    private val srv = XtreamServer("http://d.tld")

    @Test
    fun firstPlaylistBecomesActive() {
        val id = repo.add("Principale", srv, "u")
        assertEquals(id, repo.active()!!.id)
    }

    @Test
    fun secondPlaylistIsNotActive() {
        repo.add("A", srv, "u")
        val b = repo.add("B", srv, "u")
        assertFalse(repo.all().first { it.id == b }.isActive)
    }

    @Test
    fun setActiveKeepsExactlyOneActive() {
        repo.add("A", srv, "u")
        val b = repo.add("B", srv, "u")
        repo.setActive(b)
        assertEquals(listOf(b), repo.all().filter { it.isActive }.map { it.id })
    }

    @Test
    fun deletingActiveLeavesNoneActive() {
        val a = repo.add("A", srv, "u")
        repo.add("B", srv, "u")
        repo.delete(a)
        assertNull(repo.active())
    }

    @Test
    fun setActiveOnUnknownIdChangesNothing() {
        val a = repo.add("A", srv, "u")
        repo.setActive(999)
        assertEquals(a, repo.active()!!.id)
    }

    @Test
    fun allKeepsInsertionOrderAndFields() {
        repo.add("A", srv, "u1")
        repo.add("B", XtreamServer("https://autre.tld:8080"), "u2")
        assertEquals(
            listOf("A" to "http://d.tld", "B" to "https://autre.tld:8080"),
            repo.all().map { it.name to it.server.baseUrl },
        )
        assertEquals("u2", repo.all()[1].username)
    }

    /** Révision du 15/12 (Pixel) : nom, adresse et identifiant modifiables. */
    @Test
    fun updateChangesNameServerAndUsername() {
        val id = repo.add("P", XtreamServer("http://a.tld"), "moi")
        repo.update(id, "Salon", XtreamServer("http://b.tld"), "toi")
        val saved = repo.all().single()
        kotlin.test.assertEquals("Salon", saved.name)
        kotlin.test.assertEquals(XtreamServer("http://b.tld"), saved.server)
        kotlin.test.assertEquals("toi", saved.username)
        kotlin.test.assertTrue(saved.isActive)
    }
}
