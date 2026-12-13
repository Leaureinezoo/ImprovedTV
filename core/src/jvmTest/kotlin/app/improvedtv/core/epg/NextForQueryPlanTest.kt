package app.improvedtv.core.epg

import app.cash.sqldelight.db.QueryResult
import app.improvedtv.core.catalog.TestDatabase
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Revue finale 1b, I3 : la requête « programme suivant » doit retrouver chaque programme par une recherche exacte
 * dans l'index (chaîne + heure de début), pas en parcourant toute la génération du guide. Le test lit la vraie
 * requête dans Epg.sq et vérifie le plan d'exécution de SQLite.
 */
class NextForQueryPlanTest {
    private fun nextForSql(): String {
        val sq = File("src/commonMain/sqldelight/app/improvedtv/core/db/Epg.sq").readText()
        val body = sq.substringAfter("nextFor:\n").substringBefore(";")
        return body
            .replace("IN :channelIds", "IN ('a', 'b')")
            .replace(Regex(":[a-zA-Z]+"), "1")
    }

    @Test
    fun nextProgrammeUsesExactIndexLookup() {
        val t = TestDatabase()
        val plan = t.driver.executeQuery(
            null,
            "EXPLAIN QUERY PLAN " + nextForSql(),
            { c -> QueryResult.Value(buildList { while (c.next().value) add(c.getString(3)!!) }) },
            0,
        ).value
        assertTrue(
            plan.any { it.startsWith("SEARCH p ") && "channel_id=? AND start_at=?" in it },
            "plan : $plan",
        )
    }
}
