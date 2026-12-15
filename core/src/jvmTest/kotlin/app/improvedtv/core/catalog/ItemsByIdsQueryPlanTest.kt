package app.improvedtv.core.catalog

import app.cash.sqldelight.db.QueryResult
import app.improvedtv.core.db.ImprovedTVDatabase
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Revue finale 1c-1, I7 : favoris et zapping retrouvent des chaînes par identifiant. Sans index sur item_id, chaque
 * lecture parcourait tout le direct de la génération (55 000 lignes). Le test lit la vraie requête dans Catalog.sq.
 */
class ItemsByIdsQueryPlanTest {
    private fun itemsByIdsSql(): String {
        val sq = File("src/commonMain/sqldelight/app/improvedtv/core/db/Catalog.sq").readText()
        return sq.substringAfter("itemsByIds:\n").substringBefore(";")
            .replace("item_id IN ?", "item_id IN (1, 2)")
            .replace("?", "1")
    }

    private fun plan(t: TestDatabase) = t.driver.executeQuery(
        null,
        "EXPLAIN QUERY PLAN " + itemsByIdsSql(),
        { c -> QueryResult.Value(buildList { while (c.next().value) add(c.getString(3)!!) }) },
        0,
    ).value

    @Test
    fun lookupByIdUsesItemIndex() {
        val plan = plan(TestDatabase())
        assertTrue(plan.any { "CatalogItem_byItem" in it && "item_id=?" in it }, "plan : $plan")
    }

    /** Les bases déjà installées (version 1) reçoivent l'index par migration. */
    @Test
    fun migrationFromVersionOneAddsTheIndex() {
        val t = TestDatabase()
        t.driver.execute(null, "DROP INDEX CatalogItem_byItem", 0)
        ImprovedTVDatabase.Schema.migrate(t.driver, 1, 2) // migration 1.sqm seule ; 2.sqm est testée par MigrationTest
        assertEquals(1L, t.count("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'CatalogItem_byItem'"))
        assertTrue(ImprovedTVDatabase.Schema.version >= 2)
    }
}
