package app.improvedtv.core.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver

/** [url] : `jdbc:sqlite:<fichier>`, ou base en mémoire par défaut (tests). */
actual class DriverFactory(private val url: String = JdbcSqliteDriver.IN_MEMORY) {
    actual fun createDriver(): SqlDriver = JdbcSqliteDriver(url).also { ImprovedTVDatabase.Schema.create(it) }
}
