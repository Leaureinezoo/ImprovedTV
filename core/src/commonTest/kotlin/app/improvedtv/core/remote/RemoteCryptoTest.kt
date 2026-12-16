package app.improvedtv.core.remote

import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Gestion à distance (tâche R1) : même chiffrement dans le cœur (JVM, Android, tvOS) et dans la page (WebCrypto).
 * Vecteurs de RemoteVectors.kt, produits par remote/test-vectors/make-vectors.mjs.
 */
class RemoteCryptoTest {
    private fun ByteArray.hex() = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    @Test
    fun vectorsMatchWebCrypto() = runTest {
        val keys = RemoteCrypto.derive(RemoteVectors.CODE, RemoteVectors.DEVICE_ID)
        assertEquals(RemoteVectors.ENCRYPTION_KEY_HEX, keys.encryption.hex())
        assertEquals(RemoteVectors.AUTH_HEX, keys.auth.hex())
        assertEquals(RemoteVectors.AUTH_HASH_HEX, keys.authHash)
        assertEquals(RemoteVectors.PLAINTEXT, RemoteCrypto.open(keys.encryption, RemoteVectors.SEALED_BASE64))
    }

    /** Playlist protégée : la page (WebCrypto) scelle la clé des protégées par le code ; le cœur la retrouve. */
    @Test
    fun protectedVectorsMatchWebCrypto() = runTest {
        val key = RemotePayloads.unwrapProtectedKey(RemoteVectors.PIN_WRAPPED, pin = "1234", uid = "a")!!
        assertEquals(RemoteVectors.PROTECTED_KEY_HEX, key.hex())
        val clear = RemotePayloads.unprotect(RemotePlaylist(uid = "a", name = "A", protected = true, sealedDetails = RemoteVectors.SEALED_DETAILS), key)
        assertEquals(Triple("http://a.tld", "moi", "secret"), Triple(clear.address, clear.username, clear.password))
    }

    @Test
    fun sealThenOpenRoundTrips() = runTest {
        val key = Random.nextBytes(32)
        val sealed = RemoteCrypto.seal(key, "données")
        assertNotEquals(sealed, RemoteCrypto.seal(key, "données")) // nonce au hasard
        assertEquals("données", RemoteCrypto.open(key, sealed))
    }

    @Test
    fun wrongKeyFailsToOpen() = runTest {
        val sealed = RemoteCrypto.seal(Random.nextBytes(32), "secret")
        assertFails { RemoteCrypto.open(Random.nextBytes(32), sealed) }
    }

    @Test
    fun codesUseTheAlphabetAndLength() {
        repeat(50) {
            val identity = DeviceIdentities.new()
            assertTrue(Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$").matches(identity.id), identity.id)
            assertEquals(10, identity.code.length)
            assertTrue(identity.code.all { it in DeviceIdentities.ALPHABET }, identity.code)
            assertTrue(DeviceIdentities.isValidCode(DeviceIdentities.format(identity.code)))
        }
        assertEquals("K7QPM-3XW9T", DeviceIdentities.format("K7QPM3XW9T"))
        assertTrue(!DeviceIdentities.isValidCode("K7QPM-3XW9")) // trop court
        assertTrue(!DeviceIdentities.isValidCode("K7QPM-3XW91")) // 1 n'est pas dans l'alphabet
    }
}
