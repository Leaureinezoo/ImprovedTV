package app.improvedtv.core.db

import app.improvedtv.core.catalog.TestDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Phase 1c-2 : la base de l'utilisateur (version 2 sur son Pixel) passe en version 3 sans perte. */
class MigrationTest {
    private fun columns(t: TestDatabase, table: String): List<String> = t.driver.executeQuery(
        null, "PRAGMA table_info($table)",
        { c -> app.cash.sqldelight.db.QueryResult.Value(buildList { while (c.next().value) add(c.getString(1)!!) }) }, 0,
    ).value

    @Test
    fun migrationTwoToThreeKeepsDataAndAddsColumns() {
        val t = TestDatabase()
        // Retour à la version 2 : sans les colonnes ni l'index ajoutés par 2.sqm.
        listOf(
            "DROP INDEX IF EXISTS CatalogItem_byAdded",
            "ALTER TABLE CatalogItem DROP COLUMN added_at",
            "ALTER TABLE Progress DROP COLUMN series_id",
            "ALTER TABLE Progress DROP COLUMN season",
            "ALTER TABLE Progress DROP COLUMN episode",
            "ALTER TABLE Progress DROP COLUMN title",
            "ALTER TABLE Progress DROP COLUMN container_ext",
        ).forEach { t.driver.execute(null, it, 0) }
        t.driver.execute(null, "INSERT INTO Progress(playlist_id, kind, item_id, position_ms, duration_ms, updated_at) VALUES (1, 'MOVIE', 21, 5000, 10000, 7)", 0)
        t.driver.execute(null, "INSERT INTO CatalogItem(playlist_id, kind, generation, item_id, name, position) VALUES (1, 'MOVIE', 1, 21, 'Intouchables', 0)", 0)

        ImprovedTVDatabase.Schema.migrate(t.driver, 2, 3)

        assertTrue("added_at" in columns(t, "CatalogItem"))
        assertTrue(columns(t, "Progress").containsAll(listOf("series_id", "season", "episode", "title", "container_ext")))
        assertEquals(1L, t.count("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'CatalogItem_byAdded'"))
        assertEquals(1L, t.count("SELECT COUNT(*) FROM Progress WHERE item_id = 21 AND position_ms = 5000"))
        assertEquals(1L, t.count("SELECT COUNT(*) FROM CatalogItem WHERE item_id = 21"))
        assertTrue(ImprovedTVDatabase.Schema.version >= 3)
    }

    /** Révision du 15/12 : protection des playlists ; une base en version 3 (Pixel, 0.2.x) passe en 4 sans perte. */
    @Test
    fun migration3to4AddsProtectionNone() {
        val t = TestDatabase()
        t.driver.execute(null, "ALTER TABLE Playlist DROP COLUMN protection", 0)
        t.driver.execute(null, "INSERT INTO Playlist(name, server_url, username, is_active, created_at) VALUES ('P', 'http://d.tld', 'moi', 1, 7)", 0)
        ImprovedTVDatabase.Schema.migrate(t.driver, 3, 4)
        assertTrue("protection" in columns(t, "Playlist"))
        assertEquals(1L, t.count("SELECT COUNT(*) FROM Playlist WHERE name = 'P' AND is_active = 1 AND protection = 'NONE'"))
        assertEquals(4L, ImprovedTVDatabase.Schema.version)
    }
}
