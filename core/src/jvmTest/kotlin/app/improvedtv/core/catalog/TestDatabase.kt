package app.improvedtv.core.catalog

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.improvedtv.core.db.ImprovedTVDatabase

/**
 * Base SQLite en mémoire pour les tests JVM, limitée à 999 variables par requête comme le SQLite d'Android 8
 * (le SQLite de la JVM en accepte bien plus, ce qui masquerait un dépassement).
 */
internal class TestDatabase {
    val driver: SqlDriver = JdbcSqliteDriver(
        JdbcSqliteDriver.IN_MEMORY,
        java.util.Properties().apply { setProperty("limit_variable_number", "999") },
    ).also { ImprovedTVDatabase.Schema.create(it) }
    val db = ImprovedTVDatabase(driver)

    fun count(sql: String): Long =
        driver.executeQuery(null, sql, { c -> QueryResult.Value(if (c.next().value) c.getLong(0)!! else 0L) }, 0).value
}

internal fun item(id: Long, category: String? = "c", position: Int = id.toInt(), name: String = "Item $id") =
    ItemRow(id, name, category, null, null, false, null, null, null, position)

internal fun items(n: Int, category: String = "c") = (0 until n).map { item(it.toLong(), category) }
