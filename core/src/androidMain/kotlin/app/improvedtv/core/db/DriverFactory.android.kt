package app.improvedtv.core.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

actual class DriverFactory(private val context: Context, private val name: String = DATABASE_NAME) {
    actual fun createDriver(): SqlDriver = AndroidSqliteDriver(
        schema = ImprovedTVDatabase.Schema,
        context = context,
        name = name,
        callback = object : AndroidSqliteDriver.Callback(ImprovedTVDatabase.Schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                super.onConfigure(db)
                // Mode WAL : l'interface peut lire le catalogue pendant qu'un rechargement écrit.
                db.enableWriteAheadLogging()
            }
        },
    )
}
