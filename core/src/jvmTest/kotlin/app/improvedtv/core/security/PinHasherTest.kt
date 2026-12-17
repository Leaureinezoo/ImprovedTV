package app.improvedtv.core.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Révision du 15/12 : le code d'une playlist n'est jamais stocké, seulement une empreinte salée et lente. */
class PinHasherTest {
    @Test
    fun hashNeverContainsThePin() {
        val first = PinHasher.hash("1234")
        assertFalse("1234" in first)
        assertTrue(first.startsWith("pbkdf2$"))
        assertNotEquals(first, PinHasher.hash("1234")) // sel aléatoire
    }

    @Test
    fun verifyAcceptsRightRejectsWrong() {
        val stored = PinHasher.hash("2580")
        assertTrue(PinHasher.verify("2580", stored))
        assertFalse(PinHasher.verify("2581", stored))
        assertFalse(PinHasher.verify("2580", "n'importe quoi"))
    }

    /** Codes déjà enregistrés sur Android (javax.crypto, avant le passage dans le cœur) : toujours reconnus. */
    @Test
    fun verifiesHashesMadeByTheFormerAndroidImplementation() {
        val salt = ByteArray(16) { it.toByte() }
        val spec = javax.crypto.spec.PBEKeySpec("4321".toCharArray(), salt, 120_000, 256)
        val digest = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        val encoder = java.util.Base64.getEncoder()
        val stored = listOf("pbkdf2", "120000", encoder.encodeToString(salt), encoder.encodeToString(digest)).joinToString("$")
        assertTrue(PinHasher.verify("4321", stored))
        assertFalse(PinHasher.verify("4322", stored))
    }
}
