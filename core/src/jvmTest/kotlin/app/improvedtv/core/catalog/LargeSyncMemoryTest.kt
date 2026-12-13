package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageSettings
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

/** Taille réelle du catalogue de l'utilisateur (202 238 films), sous un tas de test limité à 320 Mo. */
class LargeSyncMemoryTest {
    private val entries = 202_238

    private fun hugeVodJson(): ByteArray {
        val out = ByteArrayOutputStream(entries * 300)
        out.write('['.code)
        for (i in 0 until entries) {
            if (i > 0) out.write(','.code)
            out.write(
                ("""{"stream_id":"$i","name":"FR | Film numéro $i (2024)","stream_icon":"https://img.example.tld/p/$i.jpg",""" +
                    """"category_id":"${i % 400}","container_extension":"mkv","tmdb":"${100000 + i}","rating":"7.1"}""").toByteArray(),
            )
        }
        out.write(']'.code)
        return out.toByteArray()
    }

    @Test
    fun fullMovieCatalogSyncsWithinMemoryBudget() = runTest(timeout = 5.minutes) {
        val t = TestDatabase()
        val store = CatalogStore(t.db)
        val sync = CatalogSync(store, LanguageSettings(t.db)) { 1L }
        val categories = (0 until 400).joinToString(",", "[", "]") { """{"category_id":"$it","category_name":"FR | Catégorie $it"}""" }
        val client = xtreamResponding(mapOf("get_vod_categories" to categories, "get_vod_streams" to hugeVodJson()))
        val report = sync.refresh(1L, client, setOf(CatalogKind.MOVIE)).single()
        assertEquals(entries, report.itemCount)
        assertEquals(entries, store.state(1L, CatalogKind.MOVIE)!!.itemCount)
    }
}
