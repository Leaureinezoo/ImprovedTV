package app.improvedtv.core.secret

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.security.KeyStore
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Sur appareil réel : chiffrement par une clé de l'Android Keystore, rien en clair dans les préférences. */
@RunWith(AndroidJUnit4::class)
class AndroidKeystoreSecretStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun putGetRemoveAndNothingInClear() {
        val store = AndroidKeystoreSecretStore(context)
        store.put("test.key", "mot-de-passe-très-secret")
        assertEquals("mot-de-passe-très-secret", store.get("test.key"))
        val raw = context.getSharedPreferences("secrets", Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse("mot-de-passe-très-secret" in raw)
        assertEquals("mot-de-passe-très-secret", AndroidKeystoreSecretStore(context).get("test.key"))
        store.remove("test.key")
        assertNull(store.get("test.key"))
    }

    /** Phase 1c : premiers usages simultanés (plusieurs instances) — une seule clé est créée, tous les secrets restent lisibles. */
    @Test
    fun concurrentFirstUseKeepsSecretsReadable() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("improvedtv.secrets")
        val start = CountDownLatch(1)
        val workers = (0 until 8).map { i ->
            thread {
                start.await()
                AndroidKeystoreSecretStore(context).put("concurrent.$i", "secret-$i")
            }
        }
        start.countDown()
        workers.forEach { it.join() }
        val store = AndroidKeystoreSecretStore(context)
        (0 until 8).forEach { i ->
            assertEquals("secret-$i", store.get("concurrent.$i"))
            store.remove("concurrent.$i")
        }
    }
}
