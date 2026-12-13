package app.improvedtv.core.db

import app.cash.sqldelight.db.SqlDriver

/** Fournit le pilote SQLite de la plateforme (Android, Apple, JVM). */
expect class DriverFactory {
    fun createDriver(): SqlDriver
}

fun createDatabase(factory: DriverFactory): ImprovedTVDatabase = ImprovedTVDatabase(factory.createDriver())

internal const val DATABASE_NAME = "improvedtv.db"
