package app.improvedtv.core.playlist

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CategoryRow
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.catalog.items
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.ProgrammeRow
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamServer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MaintenanceTest {
    private val t = TestDatabase()
    private val store = CatalogStore(t.db)
    private val epg = EpgStore(t.db)
    private val userData = UserDataStore(t.db) { 1L }
    private val repo = PlaylistRepository(t.db)
    private val cacheDir = Path(SystemTemporaryDirectory, "maintenance-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }

    @AfterTest
    fun cleanup() {
        SystemFileSystem.list(cacheDir).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(cacheDir)
    }

    private fun fill(playlistId: Long) {
        val g = store.beginGeneration(playlistId, CatalogKind.LIVE)
        store.insertCategories(playlistId, CatalogKind.LIVE, g, listOf(CategoryRow("c", "FR | Infos", 0, "fr")))
        store.insertItems(playlistId, CatalogKind.LIVE, g, items(3))
        store.commitGeneration(playlistId, CatalogKind.LIVE, g, 1, 3)
        store.setDecision(playlistId, CatalogKind.LIVE, "c", true)
        val e = epg.beginGeneration(playlistId)
        epg.insertProgrammes(playlistId, e, listOf(ProgrammeRow("tf1.fr", 0, 3600, "Le JT", null, null, null)))
        epg.commitGeneration(playlistId, e, 1, 1)
        userData.setFavorite(playlistId, CatalogKind.LIVE, 1, true)
        userData.saveProgress(playlistId, CatalogKind.MOVIE, 9, 1000, 5000)
    }

    @Test
    fun removesDataOfDeletedPlaylistsOnly() {
        val p = repo.add("P", XtreamServer("http://p.tld"), "u")
        val q = repo.add("Q", XtreamServer("http://q.tld"), "u")
        fill(p)
        fill(q)
        repo.delete(p) // suppression interrompue : la playlist a disparu, ses données sont restées

        assertEquals(1, Maintenance.cleanOrphans(t.db, cacheDir))

        for (table in listOf("CatalogState", "Category", "CategoryDecision", "CatalogItem", "EpgState", "Programme", "Favorite", "Progress")) {
            assertEquals(0, t.count("SELECT COUNT(*) FROM $table WHERE playlist_id = $p"), table)
            assertTrue(t.count("SELECT COUNT(*) FROM $table WHERE playlist_id = $q") > 0, table)
        }
        assertEquals(t.count("SELECT COUNT(*) FROM CatalogItem"), t.count("SELECT COUNT(*) FROM CatalogSearch"))
        assertEquals(0, Maintenance.cleanOrphans(t.db, cacheDir))
    }

    @Test
    fun removesLeftoverGuideFiles() {
        val leftover = Path(cacheDir, "xmltv-7.xml")
        val other = Path(cacheDir, "autre.txt")
        listOf(leftover, other).forEach { path -> SystemFileSystem.sink(path).buffered().use { it.writeString("x") } }

        Maintenance.cleanOrphans(t.db, cacheDir)

        assertFalse(SystemFileSystem.exists(leftover))
        assertTrue(SystemFileSystem.exists(other))
    }
}
