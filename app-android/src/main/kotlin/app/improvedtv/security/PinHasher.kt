package app.improvedtv.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Empreinte du code d'une playlist (révision du 15/12) : le code n'est jamais stocké. PBKDF2-HMAC-SHA256, sel aléatoire
 * de 16 octets, 120 000 itérations. Format : « pbkdf2$<itérations>$<sel base64>$<empreinte base64> ».
 */
object PinHasher {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val PREFIX = "pbkdf2"
    private const val SEP = '$'

    fun hash(pin: String): String {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        return listOf(PREFIX, ITERATIONS.toString(), encode(salt), encode(derive(pin, salt, ITERATIONS))).joinToString(SEP.toString())
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(SEP)
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        val salt = runCatching { Base64.getDecoder().decode(parts[2]) }.getOrNull() ?: return false
        val expected = runCatching { Base64.getDecoder().decode(parts[3]) }.getOrNull() ?: return false
        return MessageDigest.isEqual(derive(pin, salt, iterations), expected)
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
}
