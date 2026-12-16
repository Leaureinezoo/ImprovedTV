package app.improvedtv.core.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

/**
 * Une playlist gérée à distance. [rev] : révision, augmentée par l'appareil ou la page qui la modifie (le service ne
 * voit que du chiffré et ne peut pas numéroter les playlists). Playlist protégée : [address], [username] et [password]
 * sont vides et chiffrés dans [sealedDetails] par la clé des playlists protégées ; seul [name] reste lisible.
 */
@Serializable
data class RemotePlaylist(
    val uid: String,
    val name: String,
    val address: String? = null,
    val username: String? = null,
    val password: String? = null,
    val protected: Boolean = false,
    val sealedDetails: String? = null,
    val rev: Long = 1,
    val deleted: Boolean = false,
    val deletedAt: Long? = null,
)

/** Contenu chiffré déposé chez le service. [protectedKeys] : par playlist protégée, la clé des protégées scellée par son code. */
@Serializable
data class RemotePayload(
    val v: Int = 1,
    val playlists: List<RemotePlaylist> = emptyList(),
    val protectedKeys: Map<String, String> = emptyMap(),
)

@Serializable
private data class ProtectedDetails(val address: String?, val username: String?, val password: String?)

object RemotePayloads {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    fun encode(payload: RemotePayload): String = json.encodeToString(RemotePayload.serializer(), payload)

    /** Null si le contenu n'est pas lisible ou d'une version inconnue. */
    fun decode(text: String): RemotePayload? =
        runCatching { json.decodeFromString(RemotePayload.serializer(), text) }.getOrNull()?.takeIf { it.v == 1 }

    /** Déplace adresse, identifiant et mot de passe dans [RemotePlaylist.sealedDetails]. */
    suspend fun protect(playlist: RemotePlaylist, protectedKey: ByteArray): RemotePlaylist {
        val details = json.encodeToString(ProtectedDetails.serializer(), ProtectedDetails(playlist.address, playlist.username, playlist.password))
        return playlist.copy(address = null, username = null, password = null, protected = true, sealedDetails = RemoteCrypto.seal(protectedKey, details))
    }

    suspend fun unprotect(playlist: RemotePlaylist, protectedKey: ByteArray): RemotePlaylist {
        val sealed = playlist.sealedDetails ?: return playlist
        val details = json.decodeFromString(ProtectedDetails.serializer(), RemoteCrypto.open(protectedKey, sealed))
        return playlist.copy(address = details.address, username = details.username, password = details.password, sealedDetails = null)
    }

    /** La clé des playlists protégées, scellée par le code à 4 chiffres de la playlist [uid]. */
    suspend fun wrapProtectedKey(protectedKey: ByteArray, pin: String, uid: String): String =
        RemoteCrypto.seal(RemoteCrypto.derivePinKey(pin, uid), Base64.encode(protectedKey))

    /** Null si le code est faux. */
    suspend fun unwrapProtectedKey(wrapped: String, pin: String, uid: String): ByteArray? =
        runCatching { Base64.decode(RemoteCrypto.open(RemoteCrypto.derivePinKey(pin, uid), wrapped)) }.getOrNull()
}
