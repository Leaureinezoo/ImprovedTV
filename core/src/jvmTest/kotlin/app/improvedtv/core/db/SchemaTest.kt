package app.improvedtv.core.db

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals

class SchemaTest {
    @Test
    fun schemaCreatesAndFtsMatches() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ImprovedTVDatabase.Schema.create(it) }
        driver.execute(null, "INSERT INTO CatalogSearch(name_norm, item_rowid) VALUES ('fr tf1 fhd', 1)", 0)
        val hits = driver.executeQuery(
            null,
            "SELECT item_rowid FROM CatalogSearch WHERE CatalogSearch MATCH 'tf*'",
            { c -> QueryResult.Value(buildList { while (c.next().value) add(c.getLong(0)) }) },
            0,
        ).value
        assertEquals(listOf(1L), hits)
    }
}
