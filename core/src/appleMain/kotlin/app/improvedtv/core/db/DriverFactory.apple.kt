package app.improvedtv.core.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver

/**
 * [directory] : dossier de la base. Sur Apple TV, `Library/Caches` (le seul stockage local permis hors des réglages) :
 * voir AppleCore.defaultDatabaseDirectory. Null : emplacement par défaut de SQLDelight.
 */
actual class DriverFactory(private val directory: String? = null) {
    actual fun createDriver(): SqlDriver = NativeSqliteDriver(
        ImprovedTVDatabase.Schema,
        DATABASE_NAME,
        onConfiguration = { config ->
            if (directory == null) config else config.copy(extendedConfig = config.extendedConfig.copy(basePath = directory))
        },
    )
}
