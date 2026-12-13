package app.improvedtv.probe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConnectionValidationTest {
    @Test fun allPresentIsValid() = assertNull(connectionProblem("http://d.tld", "u", "p"))
    @Test fun emptyAddress() = assertEquals("Adresse manquante.", connectionProblem("  ", "u", "p"))
    @Test fun unreadableAddress() = assertEquals("Adresse illisible : « ht!tp://:: ».", connectionProblem("ht!tp://::", "u", "p"))
    @Test fun missingUsername() = assertEquals("Identifiant manquant.", connectionProblem("http://d.tld", " ", "p"))
    @Test fun missingPassword() = assertEquals("Mot de passe manquant.", connectionProblem("http://d.tld", "u", ""))
    @Test fun reportsEveryMissingField() =
        assertEquals("Identifiant manquant. Mot de passe manquant.", connectionProblem("http://d.tld", "", ""))
}
