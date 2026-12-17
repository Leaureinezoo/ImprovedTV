package app.improvedtv.core.security

import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlin.io.encoding.Base64

/**
 * Empreinte du code d'une playlist (révision du 15/12) : le code n'est jamais stocké. PBKDF2-HMAC-SHA256, sel aléatoire
 * de 16 octets, 120 000 itérations. Format : « pbkdf2$<itérations>$<sel base64>$<empreinte base64> », identique à
 * l'ancienne version Android (javax.crypto) : les codes déjà enregistrés restent valables.
 */
object PinHasher {
    private const val ITERATIONS = 120_000
    private const val PREFIX = "pbkdf2"
    private const val SEP = '$'

    fun hash(pin: String): String {
        val salt = CryptographyRandom.nextBytes(16)
        return listOf(PREFIX, ITERATIONS.toString(), Base64.encode(salt), Base64.encode(derive(pin, salt, ITERATIONS))).joinToString(SEP.toString())
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(SEP)
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 1..10_000_000 } ?: return false
        val salt = runCatching { Base64.decode(parts[2]) }.getOrNull() ?: return false
        val expected = runCatching { Base64.decode(parts[3]) }.getOrNull() ?: return false
        return constantTimeEquals(derive(pin, salt, iterations), expected)
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray =
        CryptographyProvider.Default.get(PBKDF2)
            .secretDerivation(SHA256, iterations, 256.bits, salt)
            .deriveSecretToByteArrayBlocking(pin.encodeToByteArray())

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }
}
