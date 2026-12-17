package app.improvedtv.core.remote

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.core.playlist.SavedPlaylist
import app.improvedtv.core.secret.SecretStore
import app.improvedtv.core.session.PlaylistSession
import app.improvedtv.core.xtream.XtreamServer
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** État de la gestion à distance, pour l'écran Réglages > Gestion à distance. */
data class RemoteState(
    val enabled: Boolean = false,
    val identity: DeviceIdentity? = null,
    val lastSyncEpochSeconds: Long? = null,
    val error: String? = null,
    /** Faux : le service n'est pas encore en ligne (adresse inconnue). */
    val configured: Boolean = true,
)

/**
 * Synchronisation des playlists gérées à distance (conception du 16/12, tâche R4) : au lancement puis toutes les
 * 10 minutes, l'appareil lit le contenu chiffré du service, applique les changements (ajout, modification,
 * suppression par `uid`), puis republie s'il a lui-même changé quelque chose. Rien n'est appliqué pendant un
 * chargement bloquant ([isBusy]). Hors ligne : rien ne change, nouvel essai plus tard.
 */
@OptIn(ExperimentalUuidApi::class)
class RemoteSync(
    private val api: RemoteApi?,
    private val identityStore: DeviceIdentityStore,
    private val secrets: SecretStore,
    private val db: ImprovedTVDatabase,
    private val session: PlaylistSession,
    private val playlists: PlaylistService,
    private val playlistRepo: PlaylistRepository,
    private val nowEpochSeconds: () -> Long,
    private val isBusy: () -> Boolean = { session.manualLoad.value != null },
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(
        identityStore.load().let { RemoteState(enabled = it != null, identity = it, configured = api != null) },
    )
    val state: StateFlow<RemoteState> = _state.asStateFlow()

    /** Active la gestion à distance : identité (créée au besoin), enregistrement chez le service, première synchro. */
    suspend fun enable(): DeviceIdentity {
        val service = api ?: throw RemoteException(0, "Le service de gestion à distance n'est pas encore en ligne.")
        var identity = identityStore.load() ?: DeviceIdentities.new()
        try {
            service.register(identity.id, keysFor(identity).authHash)
        } catch (e: RemoteException) {
            if (e.status != 403) throw e
            identity = DeviceIdentities.new() // identifiant déjà pris (très improbable) : un autre
            service.register(identity.id, keysFor(identity).authHash)
        }
        identityStore.save(identity)
        _state.update { it.copy(enabled = true, identity = identity, error = null) }
        syncNow()
        return identity
    }

    /** Désactive : l'enregistrement est supprimé chez le service (il contient des mots de passe). */
    suspend fun disable() {
        val identity = identityStore.load() ?: return
        api?.delete(identity.id, keysFor(identity).authHex)
        identityStore.save(null)
        listOf(KEY_FOR, KEY_ENC, KEY_AUTH, KEY_AUTH_HASH).forEach(secrets::remove)
        _state.update { RemoteState(enabled = false, configured = api != null) }
    }

    /** Nouveau code (et nouvel identifiant) : l'ancien ne permet plus rien. */
    suspend fun resetIdentity(): DeviceIdentity {
        runCatching { disable() }
        identityStore.save(null)
        return enable()
    }

    /**
     * Code (4 chiffres) d'une playlist protégée, réglé sur l'appareil : la clé des playlists protégées est déposée
     * scellée par ce code, pour que la page de gestion déverrouille la playlist avec le même code. Null : retiré.
     */
    suspend fun rememberPin(playlistId: Long, pin: String?) {
        if (pin == null) {
            db.languageQueries.putSetting(PIN_PREFIX + playlistId, "")
            return
        }
        val uid = links().firstOrNull { it.playlistId == playlistId }?.uid ?: Uuid.random().toString().also { uid ->
            val p = playlistRepo.all().firstOrNull { it.id == playlistId } ?: return
            saveLink(Link(playlistId, uid, 1, fingerprint(p, playlists.credentials(playlistId)?.password)))
        }
        db.languageQueries.putSetting(PIN_PREFIX + playlistId, uid + "|" + RemotePayloads.wrapProtectedKey(protectedKey(), pin, uid))
    }

    /** Clés scellées par les codes des playlists protégées de cet appareil (uid → clé scellée). */
    private fun pinWraps(): Map<String, String> = db.backupQueries.allSettings().executeAsList()
        .filter { it.key.startsWith(PIN_PREFIX) && it.value_.contains('|') }
        .associate { it.value_.substringBefore('|') to it.value_.substringAfter('|') }

    /** Toutes les 10 minutes tant que l'app tourne (première vérification tout de suite). */
    fun start(scope: CoroutineScope): Job = scope.launch {
        while (isActive) {
            if (identityStore.load() != null) syncNow()
            delay(PERIOD_MS)
        }
    }

    suspend fun syncNow() {
        val service = api ?: return
        val identity = identityStore.load() ?: return
        if (isBusy()) return
        mutex.withLock {
            try {
                val keys = keysFor(identity)
                repeat(3) {
                    val record = service.read(identity.id, keys.authHex)
                    val remote = record.sealedPayload?.let { RemotePayloads.decode(RemoteCrypto.open(keys.encryption, it)) } ?: RemotePayload()
                    val local = localEntries()
                    val result = RemoteMerge.merge(local, remote.playlists, nowEpochSeconds())
                    apply(result.toApplyLocally)
                    rememberLinks(result.merged)
                    val liveUids = result.merged.filterNot { it.deleted }.map { it.uid }.toSet()
                    val wraps = (remote.protectedKeys + pinWraps()).filterKeys { it in liveUids }
                    if (!result.needsPublish && wraps == remote.protectedKeys) return@withLock done()
                    val payload = remote.copy(playlists = result.merged, protectedKeys = wraps)
                    try {
                        service.write(identity.id, keys.authHex, RemoteCrypto.seal(keys.encryption, RemotePayloads.encode(payload)), record.version)
                        return@withLock done()
                    } catch (e: RemoteException) {
                        if (e.status != 409) throw e // 409 : modifié ailleurs entre-temps, on relit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteException) {
                _state.update { it.copy(error = e.message) }
            } catch (e: Exception) {
                _state.update { it.copy(error = "Synchronisation impossible : ${e.message ?: e::class.simpleName}") }
            }
        }
    }

    private fun done() = _state.update { it.copy(lastSyncEpochSeconds = nowEpochSeconds(), error = null) }

    // ------------------------------------------------------------------ appareil ↔ contenu distant

    /** Lien d'une playlist locale avec son entrée distante : uid, révision et empreinte du dernier état synchronisé. */
    private data class Link(val playlistId: Long, val uid: String, val rev: Long, val fingerprint: String)

    private fun links(): List<Link> = db.backupQueries.allSettings().executeAsList()
        .filter { it.key.startsWith(LINK_PREFIX) }
        .mapNotNull { row ->
            val parts = row.value_.split('|')
            val id = row.key.removePrefix(LINK_PREFIX).toLongOrNull() ?: return@mapNotNull null
            if (parts.size != 3) null else Link(id, parts[0], parts[1].toLongOrNull() ?: 1, parts[2])
        }

    private fun saveLink(link: Link) = db.languageQueries.putSetting(LINK_PREFIX + link.playlistId, "${link.uid}|${link.rev}|${link.fingerprint}")

    private fun removeLink(playlistId: Long) = db.languageQueries.putSetting(LINK_PREFIX + playlistId, "")

    private fun fingerprint(p: SavedPlaylist, password: String?): String =
        listOf(p.name, p.server.baseUrl, p.username, password.orEmpty(), p.protection.name).joinToString("\u0000").hashCode().toString(16)

    private suspend fun localEntries(): List<RemotePlaylist> {
        val saved = playlistRepo.all()
        val links = links().associateBy { it.playlistId }
        val entries = saved.map { p ->
            val password = playlists.credentials(p.id)?.password
            val link = links[p.id]
            val print = fingerprint(p, password)
            val rev = when {
                link == null -> 1L
                link.fingerprint != print -> link.rev + 1 // changée ici depuis la dernière synchro
                else -> link.rev
            }
            val entry = RemotePlaylist(
                uid = link?.uid ?: Uuid.random().toString(), name = p.name, address = p.server.baseUrl, username = p.username,
                password = password, protected = p.protection != ProtectionLevel.NONE, rev = rev,
            )
            if (link == null) saveLink(Link(p.id, entry.uid, rev, print))
            if (entry.protected) RemotePayloads.protect(entry, protectedKey()) else entry
        }
        // Playlists supprimées ici : une marque de suppression à publier.
        val tombstones = links.values.filter { link -> saved.none { it.id == link.playlistId } }.map { link ->
            RemotePlaylist(uid = link.uid, name = "", rev = link.rev + 1, deleted = true, deletedAt = nowEpochSeconds())
        }
        return entries + tombstones
    }

    private suspend fun apply(changes: List<RemotePlaylist>) {
        if (changes.isEmpty()) return
        val links = links()
        for (change in changes) {
            val link = links.firstOrNull { it.uid == change.uid }
            val local = link?.let { l -> playlistRepo.all().firstOrNull { it.id == l.playlistId } }
            if (change.deleted) {
                if (local != null) session.deletePlaylist(local).join()
                link?.let { removeLink(it.playlistId) }
                continue
            }
            val clear = if (change.protected && change.sealedDetails != null) {
                runCatching { RemotePayloads.unprotect(change, protectedKey()) }.getOrNull() ?: continue
            } else {
                change
            }
            val server = clear.address?.let(::XtreamServer) ?: continue
            val username = clear.username ?: continue
            if (local == null) {
                val id = playlists.add(clear.name, server, username, clear.password.orEmpty())
                saveLink(Link(id, change.uid, change.rev, ""))
            } else {
                val accountMoved = local.server != server || local.username != username
                playlistRepo.update(local.id, clear.name, server, username)
                if (clear.password != null && clear.password != playlists.credentials(local.id)?.password) {
                    playlists.updatePassword(local.id, clear.password)
                }
                session.forgetCredentials(local.id)
                if (accountMoved && local.isActive) session.startManualLoad(local.id)
            }
        }
        session.reloadPlaylists()
        // Première playlist (ajoutée depuis la page) : active d'office mais jamais chargée → chargement bloquant.
        val active = playlistRepo.active()
        if (active != null && session.manualLoad.value == null && !session.sync.isComplete(active.id)) {
            session.startManualLoad(active.id, session.missingSteps(active.id), activate = true)
        }
    }

    /** Après fusion : chaque playlist locale garde l'uid, la révision et l'empreinte de ce qui est publié. */
    private fun rememberLinks(merged: List<RemotePlaylist>) {
        val byUid = merged.associateBy { it.uid }
        val saved = playlistRepo.all()
        for (link in links()) {
            val p = saved.firstOrNull { it.id == link.playlistId }
            val entry = byUid[link.uid]
            if (p == null || entry == null || entry.deleted) {
                removeLink(link.playlistId)
            } else {
                saveLink(link.copy(rev = entry.rev, fingerprint = fingerprint(p, playlists.credentials(p.id)?.password)))
            }
        }
    }

    // ------------------------------------------------------------------ clés (gardées dans le trousseau)

    private class Keys(val encryption: ByteArray, val authHex: String, val authHash: String)

    private suspend fun keysFor(identity: DeviceIdentity): Keys {
        if (secrets.get(KEY_FOR) == identity.id) {
            val enc = secrets.get(KEY_ENC)
            val auth = secrets.get(KEY_AUTH)
            val hash = secrets.get(KEY_AUTH_HASH)
            if (enc != null && auth != null && hash != null) return Keys(Base64.decode(enc), auth, hash)
        }
        val derived = RemoteCrypto.derive(identity.code, identity.id)
        val authHex = derived.auth.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        secrets.put(KEY_ENC, Base64.encode(derived.encryption))
        secrets.put(KEY_AUTH, authHex)
        secrets.put(KEY_AUTH_HASH, derived.authHash)
        secrets.put(KEY_FOR, identity.id)
        return Keys(derived.encryption, authHex, derived.authHash)
    }

    /** Clé des playlists protégées de cet appareil (créée une fois). */
    private fun protectedKey(): ByteArray =
        secrets.get(KEY_PROTECTED)?.let { Base64.decode(it) }
            ?: CryptographyRandom.nextBytes(32).also { secrets.put(KEY_PROTECTED, Base64.encode(it)) }

    private companion object {
        const val PERIOD_MS = 10 * 60 * 1000L
        const val LINK_PREFIX = "remote.link."
        const val PIN_PREFIX = "remote.pin."
        const val KEY_FOR = "remote.keys.for"
        const val KEY_ENC = "remote.keys.enc"
        const val KEY_AUTH = "remote.keys.auth"
        const val KEY_AUTH_HASH = "remote.keys.authHash"
        const val KEY_PROTECTED = "remote.protectedKey"
    }
}
