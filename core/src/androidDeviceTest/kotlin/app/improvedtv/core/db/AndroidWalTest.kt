package app.improvedtv.core.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.db.QueryResult
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CategoryRow
import app.improvedtv.core.catalog.ItemRow
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.assertEquals

/**
 * Revue finale n° 4 : sur Android, la base doit être en mode WAL pour que l'interface puisse lire
 * le catalogue pendant qu'un rechargement écrit (sinon chaque lecture attend la fin de chaque lot).
 */
@RunWith(AndroidJUnit4::class)
class AndroidWalTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun databaseIsInWalModeAndReadsAreNotBlockedByWrites() {
        context.deleteDatabase("wal-test.db")
        val driver = DriverFactory(context, "wal-test.db").createDriver()
        val db = ImprovedTVDatabase(driver)
        val mode = driver.executeQuery(null, "PRAGMA journal_mode", { c -> QueryResult.Value(if (c.next().value) c.getString(0) else null) }, 0).value
        assertEquals("wal", mode?.lowercase())

        val store = CatalogStore(db)
        val g = store.beginGeneration(1, CatalogKind.LIVE)
        store.insertCategories(1, CatalogKind.LIVE, g, listOf(CategoryRow("c", "FR | Infos", 0, "fr")))
        store.insertItems(1, CatalogKind.LIVE, g, listOf(ItemRow(1, "FR| TF1", "c", null, null, false, null, null, null, 0)))
        store.commitGeneration(1, CatalogKind.LIVE, g, 1, 1)

        val inTransaction = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = thread {
            db.transaction {
                store.insertItems(1, CatalogKind.LIVE, g + 1, listOf(ItemRow(2, "FR| M6", "c", null, null, false, null, null, null, 0)))
                inTransaction.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
        }
        try {
            inTransaction.await(5, TimeUnit.SECONDS)
            val reader = Executors.newSingleThreadExecutor()
            val read = reader.submit<Int> { store.items(1, CatalogKind.LIVE, "c", 0, 10).size }
            assertEquals(1, read.get(2, TimeUnit.SECONDS)) // une lecture bloquée ferait échouer ce get par délai dépassé
            reader.shutdown()
        } finally {
            release.countDown()
            writer.join()
            driver.close()
            context.deleteDatabase("wal-test.db")
        }
    }
}
