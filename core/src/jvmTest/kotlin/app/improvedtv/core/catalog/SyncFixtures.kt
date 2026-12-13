package app.improvedtv.core.catalog

import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.XtreamServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

internal val SYNC_CREDS = XtreamCredentials(XtreamServer("http://d.tld"), "moi", "secret")

/**
 * Client Xtream simulé qui répond selon le paramètre `action` (liste vide par défaut) ; `xmltv.php` est servi
 * par la clé "xmltv". Une valeur peut être un texte, des octets, ou une fabrique de ByteReadChannel (gros corps en flux).
 */
internal fun xtreamResponding(bodies: Map<String, Any>, delayMs: Long = 0): XtreamClient =
    XtreamClient(
        SYNC_CREDS,
        HttpClient(
            MockEngine { request ->
                if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
                val key = if (request.url.encodedPath.endsWith("/xmltv.php")) "xmltv" else request.url.parameters["action"]
                val headers = headersOf(HttpHeaders.ContentType, "application/json")
                when (val body = bodies[key] ?: "[]") {
                    is ByteArray -> respond(body, HttpStatusCode.OK, headers)
                    is Function0<*> -> respond(body() as io.ktor.utils.io.ByteReadChannel, HttpStatusCode.OK, headers)
                    else -> respond(body.toString().encodeToByteArray(), HttpStatusCode.OK, headers)
                }
            },
        ),
    )

internal val OK_CATALOG: Map<String, Any> = mapOf(
    "get_live_categories" to """[{"category_id":"1","category_name":"FR | Généraliste"},{"category_id":"2","category_name":"DE | Sport"}]""",
    "get_live_streams" to """[{"stream_id":10,"name":"FR| TF1 FHD","category_id":"1"},{"stream_id":11,"name":"DE| ZDF","category_id":"2"}]""",
    "get_vod_categories" to """[{"category_id":"3","category_name":"FR | Films"}]""",
    "get_vod_streams" to """[{"stream_id":20,"name":"Les Misérables","category_id":"3","container_extension":"mkv"},
        {"stream_id":21,"name":"Intouchables","category_id":"3","container_extension":"mp4","tmdb":"77338"}]""",
    "get_series_categories" to """[{"category_id":"4","category_name":"FR | Séries"}]""",
    "get_series" to """[{"series_id":30,"name":"Lupin","category_id":"4","tmdb":"96677"}]""",
)
