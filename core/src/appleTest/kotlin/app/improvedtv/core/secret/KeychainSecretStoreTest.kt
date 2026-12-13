package app.improvedtv.core.secret

import platform.Security.errSecNotAvailable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Revue finale n° 5 : exécute réellement le code Keychain sur simulateur.
 * Le binaire de test Kotlin/Native n'est pas une app : le simulateur peut lui refuser tout Keychain
 * (errSecNotAvailable). Dans ce cas on vérifie que l'échec remonte clairement (plus jamais en silence) ;
 * sinon, aller-retour complet, mise à jour comprise.
 */
class KeychainSecretStoreTest {
    private val store = KeychainSecretStore(service = "app.improvedtv.test")

    private fun keychainAvailable(): Boolean = try {
        store.remove("test.key")
        true
    } catch (e: KeychainException) {
        if (e.status != errSecNotAvailable) throw e
        false
    }

    @Test
    fun putGetUpdateRemoveOrFailLoudly() {
        if (!keychainAvailable()) {
            val e = assertFailsWith<KeychainException> { store.put("test.key", "secret-de-test") }
            assertEquals(errSecNotAvailable, e.status)
            assertEquals(false, e.message!!.contains("secret-de-test"))
            return
        }
        store.put("test.key", "premier")
        assertEquals("premier", store.get("test.key"))
        store.put("test.key", "second")
        assertEquals("second", store.get("test.key"))
        store.remove("test.key")
        assertNull(store.get("test.key"))
    }
}
