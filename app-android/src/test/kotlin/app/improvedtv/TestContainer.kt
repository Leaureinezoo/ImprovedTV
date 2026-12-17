package app.improvedtv

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.xtream.XtreamClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.io.files.Path
import java.nio.file.Files
import java.util.Properties

internal const val TEST_NOW = 1_797_190_200L // 13/12/2026 20:30 (Paris)

internal const val AUTH_OK =
    """{"user_info":{"auth":1,"status":"Active","exp_date":"1800000000","max_connections":"1","active_cons":"0","allowed_output_formats":["m3u8","ts"]},"server_info":{}}"""
internal const val AUTH_ZERO = """{"user_info":{"auth":0}}"""

/** Direct : une catégorie française (TF1, France 2) et une allemande (ZDF), plus une catégorie non reconnue. */
internal val LIVE_CATALOG: Map<String, String> = mapOf(
    "auth" to AUTH_OK,
    "get_live_categories" to """[{"category_id":"1","category_name":"FR | Généraliste"},{"category_id":"2","category_name":"DE | Sport"},{"category_id":"3","category_name":"Événements"}]""",
    "get_live_streams" to """[{"stream_id":10,"name":"FR| TF1 FHD","category_id":"1","epg_channel_id":"tf1.fr"},
        {"stream_id":12,"name":"FR| France 2 HD","category_id":"1","epg_channel_id":"france2.fr"},
        {"stream_id":11,"name":"DE| ZDF","category_id":"2","epg_channel_id":"zdf.de"},
        {"stream_id":13,"name":"Match du soir","category_id":"3"}]""",
)

/** Films et séries : deux films français datés, un film dans une catégorie non reconnue, une série française. */
internal val VOD_CATALOG: Map<String, String> = mapOf(
    "get_vod_categories" to """[{"category_id":"3","category_name":"FR | Films"},{"category_id":"5","category_name":"Inconnu"}]""",
    "get_vod_streams" to """[{"stream_id":20,"name":"Les Misérables","category_id":"3","container_extension":"mkv","added":"100"},
        {"stream_id":21,"name":"Intouchables","category_id":"3","container_extension":"mp4","added":"300"},
        {"stream_id":22,"name":"Film mystère","category_id":"5","container_extension":"mp4","added":"400"}]""",
    "get_series_categories" to """[{"category_id":"4","category_name":"FR | Séries"}]""",
    "get_series" to """[{"series_id":30,"name":"Lupin","category_id":"4","last_modified":"200"}]""",
    "get_series_info" to """{"episodes":{"1":[{"id":"3001","episode_num":1,"title":"Chapitre 1","container_extension":"mkv","season":1},
        {"id":"3002","episode_num":2,"title":"Chapitre 2","container_extension":"mkv","season":1}],
        "2":[{"id":"3101","episode_num":1,"title":"Chapitre 6","container_extension":"mkv","season":2}]}}""",
)

/** Guide : « Le JT » en cours sur TF1 à [TEST_NOW], puis « Météo ». */
internal val GUIDE: String = run {
    fun t(epoch: Long) = java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(java.time.ZoneOffset.UTC)
        .format(java.time.Instant.ofEpochSecond(epoch)) + " +0000"
    fun prog(channel: String, title: String, start: Long, stop: Long) =
        """<programme start="${t(start)}" stop="${t(stop)}" channel="$channel"><title>$title</title></programme>"""
    "<tv>" + prog("tf1.fr", "Le JT", TEST_NOW - 1800, TEST_NOW + 900) + prog("tf1.fr", "Météo", TEST_NOW + 900, TEST_NOW + 1200) + "</tv>"
}

/**
 * Conteneur de l'app sur la JVM : base SQLite en mémoire, secrets en mémoire, client Xtream simulé qui répond
 * selon le paramètre `action` (clé "auth" sans action, "xmltv" pour le guide ; liste vide par défaut).
 */
/** Trousseau en mémoire qui compte les lectures (le Keystore d'Android coûte cher à chaque déchiffrement). */
internal class CountingSecretStore : app.improvedtv.core.secret.SecretStore {
    private val inner = InMemorySecretStore()
    @Volatile var reads = 0
    override fun put(key: String, value: String) = inner.put(key, value)
    override fun get(key: String): String? = inner.get(key).also { reads++ }
    override fun remove(key: String) = inner.remove(key)
}

internal class TestApp(var bodies: Map<String, String> = LIVE_CATALOG + ("xmltv" to GUIDE)) {
    val requests: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    val secrets = CountingSecretStore()
    @Volatile var now = TEST_NOW
    @Volatile var delayMs = 0L
    @Volatile var elapsedMs = 0L
    val engine = app.improvedtv.player.FakeEngine()
    val container = AppContainer(
        db = ImprovedTVDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { setProperty("limit_variable_number", "999") })
                .also { ImprovedTVDatabase.Schema.create(it) },
        ),
        secrets = secrets,
        cacheDir = Path(Files.createTempDirectory("improvedtv-test").toString()),
        clientFor = { creds ->
            XtreamClient(
                creds,
                HttpClient(
                    MockEngine { request ->
                        if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
                        val key = when {
                            request.url.encodedPath.endsWith("/xmltv.php") -> "xmltv"
                            else -> request.url.parameters["action"] ?: "auth"
                        }
                        requests += key
                        respond((bodies[key] ?: "[]").encodeToByteArray(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    },
                ),
            )
        },
        nowEpochSeconds = { now },
        elapsedMillis = { elapsedMs },
        engineFactory = { engine },
        remoteBaseUrl = "",
    )
}

/** Ajoute une playlist active et charge tout (direct, guide, films, séries), comme après le premier lancement. */
internal suspend fun TestApp.loadedPlaylist(): Long {
    val id = container.playlists.add("P", app.improvedtv.core.xtream.XtreamServer("http://d.tld"), "moi", "secret")
    container.sync.refreshAll(id)
    container.reloadPlaylists()
    return id
}
