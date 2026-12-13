package app.improvedtv.core.secret

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Revue finale n° 5 : aller-retour réel dans le Keychain (simulateurs iOS/tvOS), mise à jour comprise. */
class KeychainSecretStoreTest {
    private val store = KeychainSecretStore(service = "app.improvedtv.test")

    @Test
    fun putGetUpdateRemove() {
        store.remove("test.key")
        store.put("test.key", "premier")
        assertEquals("premier", store.get("test.key"))
        store.put("test.key", "second") // mise à jour d'un élément existant
        assertEquals("second", store.get("test.key"))
        store.remove("test.key")
        assertNull(store.get("test.key"))
    }
}
