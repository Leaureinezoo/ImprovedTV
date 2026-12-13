package app.improvedtv.core.xtream

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Reproduit le plantage observé sur le Pixel : un catalogue de films de ~45 Mo épuisait la mémoire
 * (texte complet + arbre JSON). Le tas des tests JVM est limité (voir core/build.gradle.kts)
 * pour rester proche des 256 Mo qu'Android accorde à l'app.
 */
class LargeCatalogMemoryTest {
    private val entries = 130_000

    private fun hugeVodJson(): ByteArray {
        val out = ByteArrayOutputStream(entries * 360)
        out.write('['.code)
        for (i in 0 until entries) {
            if (i > 0) out.write(','.code)
            out.write(
                ("""{"num":$i,"name":"FR | Film numéro $i (2024) - Version française intégrale","stream_type":"movie",""" +
                    """"stream_id":"$i","stream_icon":"https://images.example.tld/posters/w600/$i-affiche-du-film.jpg",""" +
                    """"rating":"7.2","rating_5based":3.6,"added":"1700000000","category_id":"${i % 400}",""" +
                    """"container_extension":"mkv","custom_sid":"","direct_source":"","tmdb":"${100000 + i}"}""").toByteArray(),
            )
        }
        out.write(']'.code)
        return out.toByteArray()
    }

    @Test
    fun hugeVodListIsDecodedWithinMemoryBudget() = runTest {
        val body = hugeVodJson()
        val client = XtreamClient(
            CREDS,
            HttpClient(MockEngine { respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }),
        )
        val list = client.vodStreams()
        assertEquals(entries, list.size)
        assertEquals("mkv", list.last().containerExtension)
        assertEquals(100000L + entries - 1, list.last().tmdbId)
    }
}
