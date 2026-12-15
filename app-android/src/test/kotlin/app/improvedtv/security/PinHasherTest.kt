package app.improvedtv.security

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
}
