package app.improvedtv.core.remote

import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA256
import kotlin.io.encoding.Base64

/** Clés tirées du code d'accès d'un appareil : [encryption] chiffre le contenu, [auth] prouve le code au service. */
class RemoteKeys(val encryption: ByteArray, val auth: ByteArray, val authHash: String)

/**
 * Chiffrement de la gestion à distance (conception du 16/12, § 6.2 et 6.7), identique au WebCrypto de la page :
 * PBKDF2-SHA256 (200 000 itérations, sel = identifiant) → 32 octets → HKDF-SHA256 (infos `improvedtv-enc` et
 * `improvedtv-auth`, sel vide) ; AES-256-GCM, nonce de 12 octets au hasard placé devant le chiffré, le tout en base64.
 */
object RemoteCrypto {
    const val ITERATIONS = 200_000
    private val provider get() = CryptographyProvider.Default

    suspend fun derive(code: String, deviceId: String): RemoteKeys {
        val master = provider.get(PBKDF2)
            .secretDerivation(SHA256, ITERATIONS, 256.bits, deviceId.encodeToByteArray())
            .deriveSecretToByteArray(code.encodeToByteArray())
        val encryption = hkdf(master, "improvedtv-enc")
        val auth = hkdf(master, "improvedtv-auth")
        return RemoteKeys(encryption, auth, provider.get(SHA256).hasher().hash(auth).toHex())
    }

    /** Clé tirée du code à 4 chiffres d'une playlist protégée (§ 6.8). */
    suspend fun derivePinKey(pin: String, salt: String): ByteArray {
        val master = provider.get(PBKDF2)
            .secretDerivation(SHA256, ITERATIONS, 256.bits, ("pin:" + salt).encodeToByteArray())
            .deriveSecretToByteArray(pin.encodeToByteArray())
        return hkdf(master, "improvedtv-pin")
    }

    suspend fun seal(key: ByteArray, plaintext: String): String =
        Base64.encode(cipher(key).encrypt(plaintext.encodeToByteArray()))

    /** Lève une exception si la clé est fausse ou le contenu altéré. */
    suspend fun open(key: ByteArray, sealed: String): String =
        cipher(key).decrypt(Base64.decode(sealed)).decodeToString()

    private suspend fun cipher(key: ByteArray) =
        provider.get(AES.GCM).keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, key).cipher()

    private suspend fun hkdf(master: ByteArray, info: String): ByteArray =
        provider.get(HKDF).secretDerivation(SHA256, 256.bits, ByteArray(0), info.encodeToByteArray()).deriveSecretToByteArray(master)

    private fun ByteArray.toHex() = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}
