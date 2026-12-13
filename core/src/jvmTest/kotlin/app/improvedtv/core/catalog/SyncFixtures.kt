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

/** Client Xtream simulé qui répond selon le paramètre `action` (liste vide par défaut). */
internal fun xtreamResponding(bodies: Map<String, Any>, delayMs: Long = 0): XtreamClient =
    XtreamClient(
        SYNC_CREDS,
        HttpClient(
            MockEngine { request ->
                if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
                val body = bodies[request.url.parameters["action"]] ?: "[]"
                val bytes = if (body is ByteArray) body else body.toString().encodeToByteArray()
                respond(bytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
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
