package app.improvedtv.core.remote

import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.CategoryFilter
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.EpgSync
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.session.PlaylistSession
import app.improvedtv.core.sync.SyncCoordinator
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Gestion à distance (tâche R4) : la synchronisation dans l'app, contre un faux service (même API que remote/worker). */
class RemoteSyncTest {
    /** Faux service : un enregistrement par appareil, contrôle de la clé et versions conditionnelles. */
    private class FakeService {
        var authHash: String? = null
        var payload: String? = null
        var version = 0
        var down = false

        suspend fun answer(request: HttpRequestData) = run {
            if (down) return@run 503 to "{}"
            val token = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
            val tokenHash = token?.let { sha256Hex(it) }
            val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString()
            when (request.method) {
                HttpMethod.Post -> {
                    val hash = Json.parseToJsonElement(body!!).jsonObject["authHash"]!!.jsonPrimitive.content
                    when {
                        authHash == null -> { authHash = hash; 201 to """{"version":0}""" }
                        authHash == hash -> 200 to """{"version":$version}"""
                        else -> 403 to "{}"
                    }
                }
                HttpMethod.Get -> if (tokenHash != authHash) 401 to "{}" else 200 to JsonObject(mapOf("version" to JsonPrimitive(version), "payload" to JsonPrimitive(payload))).toString()
                HttpMethod.Put -> {
                    if (tokenHash != authHash) return@run 401 to "{}"
                    val json = Json.parseToJsonElement(body!!).jsonObject
                    if (json["baseVersion"]!!.jsonPrimitive.int != version) return@run 409 to """{"version":$version}"""
                    payload = json["payload"]!!.jsonPrimitive.content
                    version++
                    200 to """{"version":$version}"""
                }
                HttpMethod.Delete -> { authHash = null; payload = null; version = 0; 204 to "" }
                else -> 405 to "{}"
            }
        }

        private fun sha256Hex(hex: String): String {
            val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            return java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        }
    }

    private val now = 1_800_000_000L
    private val t = TestDatabase()
    private val settings = LanguageSettings(t.db)
    private val catalogStore = CatalogStore(t.db)
    private val epgStore = EpgStore(t.db)
    private val secrets = InMemorySecretStore()
    private val repo = PlaylistRepository(t.db) { now }
    private val playlists = PlaylistService(repo, secrets, catalogStore, UserDataStore(t.db) { now }, epgStore)
    private val cacheDir = Path(SystemTemporaryDirectory, "remote-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val noNetwork = { creds: app.improvedtv.core.xtream.XtreamCredentials ->
        XtreamClient(creds, HttpClient(MockEngine { respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }))
    }
    private val sync = SyncCoordinator(playlists, CatalogSync(catalogStore, settings) { now }, EpgSync(t.db, epgStore, settings, cacheDir, { now }), catalogStore, epgStore, noNetwork) { now }
    private val session = PlaylistSession(t.db, cacheDir, sync, repo, playlists, catalogStore, epgStore, settings, CategoryFilter(catalogStore, settings), CoroutineScope(SupervisorJob() + Dispatchers.IO)) {}
    private val service = FakeService()
    private var busy = false
    private val identityStore = SecretIdentityStore(secrets)
    private val remote = RemoteSync(
        api = RemoteApi("https://remote.test", HttpClient(MockEngine { request ->
            val (status, body) = service.answer(request)
            respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
        })),
        identityStore = identityStore,
        secrets = secrets,
        db = t.db,
        session = session,
        playlists = playlists,
        playlistRepo = repo,
        nowEpochSeconds = { now },
        isBusy = { busy },
    )

    private suspend fun remotePayload(): RemotePayload {
        val identity = identityStore.load()!!
        val keys = RemoteCrypto.derive(identity.code, identity.id)
        return RemotePayloads.decode(RemoteCrypto.open(keys.encryption, service.payload!!))!!
    }

    private suspend fun setRemote(payload: RemotePayload) {
        val identity = identityStore.load()!!
        service.payload = RemoteCrypto.seal(RemoteCrypto.derive(identity.code, identity.id).encryption, RemotePayloads.encode(payload))
        service.version++
    }

    @Test
    fun enableRegistersAndPublishesLocalPlaylists() = runTest {
        playlists.add("Salon", XtreamServer("http://a.tld"), "moi", "secret")
        val identity = remote.enable()
        assertTrue(DeviceIdentities.isValidCode(identity.code))
        val published = remotePayload().playlists.single()
        assertEquals(listOf("Salon", "http://a.tld", "moi", "secret"), listOf(published.name, published.address, published.username, published.password))
        assertTrue(remote.state.value.enabled)
    }

    @Test
    fun remoteAddCreatesPlaylistAndSecret() = runTest {
        remote.enable()
        setRemote(RemotePayload(playlists = listOf(RemotePlaylist(uid = "u1", name = "Chambre", address = "http://b.tld", username = "toi", password = "mdp", rev = 1))))
        remote.syncNow()
        val added = repo.all().single()
        assertEquals("Chambre", added.name)
        assertEquals("mdp", playlists.credentials(added.id)?.password)
    }

    @Test
    fun remoteDeleteOfActiveFollowsLocalRule() = runTest {
        val a = playlists.add("A", XtreamServer("http://a.tld"), "moi", "secret")
        remote.enable()
        val uid = remotePayload().playlists.single().uid
        setRemote(RemotePayload(playlists = listOf(RemotePlaylist(uid = uid, name = "A", rev = 5, deleted = true, deletedAt = now))))
        remote.syncNow()
        assertTrue(repo.all().none { it.id == a })
        assertNull(repo.active()) // aucune autre playlist complète : écran Playlists
    }

    @Test
    fun localEditIsPublished() = runTest {
        val a = playlists.add("A", XtreamServer("http://a.tld"), "moi", "secret")
        remote.enable()
        repo.update(a, "Salon", XtreamServer("http://a.tld"), "moi")
        remote.syncNow()
        val p = remotePayload().playlists.single()
        assertEquals("Salon", p.name)
        assertEquals(2L, p.rev)
    }

    @Test
    fun notAppliedDuringManualLoad() = runTest {
        remote.enable()
        setRemote(RemotePayload(playlists = listOf(RemotePlaylist(uid = "u1", name = "Chambre", address = "http://b.tld", username = "toi", password = "mdp", rev = 1))))
        busy = true
        remote.syncNow()
        assertTrue(repo.all().isEmpty())
        busy = false
        remote.syncNow()
        assertEquals(1, repo.all().size)
    }

    @Test
    fun offlineChangesNothing() = runTest {
        playlists.add("A", XtreamServer("http://a.tld"), "moi", "secret")
        remote.enable()
        service.down = true
        remote.syncNow()
        assertNotNull(remote.state.value.error)
        assertEquals(1, repo.all().size)
    }

    @Test
    fun disableDeletesRemoteRecord() = runTest {
        remote.enable()
        remote.disable()
        assertNull(service.authHash)
        assertNull(identityStore.load())
        assertTrue(!remote.state.value.enabled)
    }

    /** Playlist protégée : avec le code réglé sur l'appareil, la page retrouve la clé et lit les détails. */
    @Test
    fun protectedPlaylistIsUnlockableOnThePageWithItsPin() = runTest {
        val a = playlists.add("Enfants", XtreamServer("http://a.tld"), "moi", "secret")
        repo.setProtection(a, app.improvedtv.core.playlist.ProtectionLevel.PARENTAL)
        remote.enable()
        remote.rememberPin(a, "1234")
        remote.syncNow()
        val payload = remotePayload()
        val entry = payload.playlists.single()
        kotlin.test.assertNull(entry.password) // rien en clair
        val key = RemotePayloads.unwrapProtectedKey(payload.protectedKeys.getValue(entry.uid), "1234", entry.uid)!!
        assertEquals("secret", RemotePayloads.unprotect(entry, key).password)
    }

    /** Première playlist ajoutée depuis la page : elle devient active et son chargement (bloquant) démarre tout seul. */
    @Test
    fun remoteAddOnEmptyDeviceStartsTheLoad() = runTest {
        remote.enable()
        setRemote(RemotePayload(playlists = listOf(RemotePlaylist(uid = "u1", name = "Chambre", address = "http://b.tld", username = "toi", password = "mdp", rev = 1))))
        val seen = java.util.Collections.synchronizedList(mutableListOf<app.improvedtv.core.session.ManualLoad?>())
        val watcher = backgroundScope.launch(Dispatchers.Unconfined) { session.manualLoad.collect { seen += it } }
        remote.syncNow()
        val id = repo.all().single().id
        assertTrue(seen.any { it?.playlistId == id }, "$seen")
        watcher.cancel()
    }
}
