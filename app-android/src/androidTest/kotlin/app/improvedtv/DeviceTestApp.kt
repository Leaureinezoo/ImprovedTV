package app.improvedtv

import android.view.SurfaceView
import androidx.test.platform.app.InstrumentationRegistry
import app.improvedtv.core.db.DriverFactory
import app.improvedtv.core.db.createDatabase
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamServer
import app.improvedtv.player.PlaybackEngine
import app.improvedtv.player.TechInfo
import app.improvedtv.player.TrackKind
import app.improvedtv.player.TrackOption
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.io.files.Path
import java.util.Collections

internal const val DEVICE_NOW = 1_797_190_200L

/** Lecteur simulé sur appareil : retient les flux ouverts, sans réseau ni décodage. */
internal class RecordingEngine : PlaybackEngine {
    val loads: MutableList<String> = Collections.synchronizedList(mutableListOf())
    override var listener: PlaybackEngine.Listener? = null
    override val techInfo = MutableStateFlow(TechInfo())
    override val videoAspect = MutableStateFlow<Float?>(16f / 9f)
    override val cues = MutableStateFlow<List<androidx.media3.common.text.Cue>>(emptyList())
    override val tracks = MutableStateFlow<Map<TrackKind, List<TrackOption>>>(
        mapOf(
            TrackKind.AUDIO to listOf(
                TrackOption("1:0", "Français · stéréo", selected = true, supported = true),
                TrackOption("1:1", "Anglais · 5.1 · Dolby Digital", selected = false, supported = true),
            ),
        ),
    )
    val selections: MutableList<Pair<TrackKind, String?>> = Collections.synchronizedList(mutableListOf())
    val seeks: MutableList<Long> = Collections.synchronizedList(mutableListOf())
    @Volatile var position = 0L
    @Volatile var duration = 6_000_000L
    override val playing = MutableStateFlow(false)
    override fun load(url: String, playWhenReady: Boolean) { loads += url }
    override fun play() { playing.value = true }
    override fun pause() { playing.value = false }
    @Volatile var stops = 0
    override fun stop() { stops++; playing.value = false }
    override fun seekTo(positionMs: Long) { seeks += positionMs; position = positionMs }
    override fun positionMs(): Long = position
    override fun durationMs(): Long = duration
    override fun attach(surface: SurfaceView?) {}
    override fun detach(surface: SurfaceView?) {}
    override fun estimatedFps(): Float? = null
    override fun selectTrack(kind: TrackKind, id: String?) { selections += kind to id }
}

/** Conteneur sur une base de test dédiée (jamais celle de l'app), fournisseur simulé, lecteur simulé. */
internal class DeviceTestApp(dbName: String, extraHiddenCategories: Int = 0) {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    val engine = RecordingEngine()
    @Volatile var delayMs = 0L
    private val extraCategories = (1..extraHiddenCategories).joinToString("") { """,{"category_id":"x$it","category_name":"DE | Kanal $it"}""" }
    @Volatile var overrides: Map<String, String> = emptyMap()
    private val bodies = mapOf(
        "auth" to """{"user_info":{"auth":1,"status":"Active"}}""",
        "get_live_categories" to """[{"category_id":"1","category_name":"FR | Généraliste"},{"category_id":"3","category_name":"Événements"}$extraCategories]""",
        "get_live_streams" to """[{"stream_id":10,"name":"FR| TF1 FHD","category_id":"1","epg_channel_id":"tf1.fr"},
            {"stream_id":12,"name":"FR| France 2 HD","category_id":"1","epg_channel_id":"france2.fr"},
            {"stream_id":13,"name":"Match du soir","category_id":"3"}]""",
        "get_vod_categories" to """[{"category_id":"3","category_name":"FR | Films"}]""",
        "get_vod_streams" to """[{"stream_id":20,"name":"Les Misérables","category_id":"3","container_extension":"mkv","added":"100"},
            {"stream_id":21,"name":"Intouchables","category_id":"3","container_extension":"mp4","added":"300"}]""",
        "get_series_categories" to """[{"category_id":"4","category_name":"FR | Séries"}]""",
        "get_series" to """[{"series_id":30,"name":"Lupin","category_id":"4","last_modified":"200"}]""",
        "get_vod_info" to """{"info":{"plot":"Philippe engage Driss.","genre":"Comédie","releasedate":"2011-11-02","duration_secs":6720,"rating":"8.5","cast":"Omar Sy"}}""",
        "get_series_info" to """{"episodes":{"1":[{"id":"3001","episode_num":1,"title":"Chapitre 1","container_extension":"mkv","season":1},
            {"id":"3002","episode_num":2,"title":"Chapitre 2","container_extension":"mkv","season":1}],
            "2":[{"id":"3101","episode_num":1,"title":"Chapitre 6","container_extension":"mkv","season":2}]}}""",
        "xmltv" to """<tv><programme start="20261213190000 +0000" stop="20261213201500 +0000" channel="tf1.fr"><title>Le JT</title></programme></tv>""",
    )

    init {
        context.deleteDatabase(dbName)
    }

    val container = AppContainer(
        db = createDatabase(DriverFactory(context, dbName)),
        secrets = InMemorySecretStore(),
        cacheDir = Path(context.cacheDir.path),
        clientFor = { creds ->
            XtreamClient(creds, HttpClient(MockEngine { request ->
                if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
                val key = if (request.url.encodedPath.endsWith("/xmltv.php")) "xmltv" else request.url.parameters["action"] ?: "auth"
                respond((overrides[key] ?: bodies[key] ?: "[]").encodeToByteArray(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }))
        },
        nowEpochSeconds = { DEVICE_NOW },
        engineFactory = { engine },
        remoteBaseUrl = "",
    )

    /** Id de la playlist chargée par [load]. */
    suspend fun load(): Long {
        val id = container.playlists.add("P", XtreamServer("http://d.tld"), "moi", "secret")
        container.sync.refreshAll(id)
        container.reloadPlaylists()
        return id
    }
}

/**
 * Une box Google TV n'a pas d'écran tactile : Compose y est toujours en mode « clavier », où tous les éléments
 * cliquables (y compris ceux de Material 3) prennent le focus. Le Pixel des tests est tactile : on impose ce mode.
 */
@androidx.compose.runtime.Composable
internal fun TvInputMode(content: @androidx.compose.runtime.Composable () -> Unit) {
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    androidx.compose.runtime.LaunchedEffect(Unit) { inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
    content()
}
