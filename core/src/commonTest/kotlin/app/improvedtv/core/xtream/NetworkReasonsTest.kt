package app.improvedtv.core.xtream

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Séance Apple TV (17/12) : l'erreur réseau brute d'Apple s'affichait telle quelle, adresse du serveur comprise. */
class NetworkReasonsTest {
    private val raw = "Exception in http request: Error Domain=NSURLErrorDomain Code=-1022 \"The resource could not be loaded\" " +
        "UserInfo={NSErrorFailingURLStringKey=http://line.example.top/player_api.php?username=***&password=***&action=get_live_categories}"

    @Test
    fun appleNetworkErrorsBecomeShortFrenchMessages() {
        assertEquals("Connexion non sécurisée (http) refusée par l’appareil.", NetworkReasons.describe(raw))
        assertEquals("Pas de connexion Internet.", NetworkReasons.describe("Error Domain=NSURLErrorDomain Code=-1009 \"offline\""))
        assertEquals("Le serveur du fournisseur ne répond pas (délai dépassé).", NetworkReasons.describe("Error Domain=NSURLErrorDomain Code=-1001 \"timed out\""))
        assertEquals("Serveur du fournisseur introuvable ou injoignable.", NetworkReasons.describe("Error Domain=NSURLErrorDomain Code=-1003 \"host\""))
        assertEquals("Serveur du fournisseur injoignable (erreur réseau -1200).", NetworkReasons.describe("Error Domain=NSURLErrorDomain Code=-1200 \"ssl\""))
        assertFalse("line.example.top" in NetworkReasons.describe(raw))
    }

    @Test
    fun otherMessagesAreKept() {
        assertEquals("Connection refused", NetworkReasons.describe("Connection refused"))
    }
}
