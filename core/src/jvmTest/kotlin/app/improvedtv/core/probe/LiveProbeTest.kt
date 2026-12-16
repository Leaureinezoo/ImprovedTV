package app.improvedtv.core.probe

import app.improvedtv.core.xtream.XtreamClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** App d'essai Apple TV (étape 1, tâche 1) : première chaîne du fournisseur, en M3U8. */
class LiveProbeTest {
    private val address = "http://d.tld/get.php?username=moi&password=secret&type=m3u_plus"

    private fun client(formats: String, streams: String = STREAMS) = { creds: app.improvedtv.core.xtream.XtreamCredentials ->
        XtreamClient(
            creds,
            HttpClient(MockEngine { request ->
                val body = when (request.url.parameters["action"]) {
                    null -> """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":[$formats]}}"""
                    "get_live_streams" -> streams
                    else -> "[]"
                }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }),
        )
    }

    @Test
    fun picksFirstFrenchChannelInM3u8() = runTest {
        val result = assertIs<ProbeResult.Playable>(LiveProbe.firstLiveUrl(address, client(""""m3u8","ts"""")))
        assertEquals("http://d.tld/live/moi/secret/12.m3u8", result.url)
        assertEquals("TF1", result.channelName)
    }

    @Test
    fun providerWithoutM3u8IsRefused() = runTest {
        val result = assertIs<ProbeResult.Failed>(LiveProbe.firstLiveUrl(address, client(""""ts"""")))
        assertEquals("Ce fournisseur ne propose pas de flux lisible par l'Apple TV pour l'instant.", result.reason)
    }

    /** Séance Apple TV : « Compte refusé ou indisponible » ne disait pas pourquoi. */
    @Test
    fun refusedAccountSaysWhy() = runTest {
        val refused = { creds: app.improvedtv.core.xtream.XtreamCredentials ->
            XtreamClient(creds, HttpClient(MockEngine { respond("""{"user_info":{"auth":0}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }))
        }
        assertEquals("Identifiant ou mot de passe refusé.", assertIs<ProbeResult.Failed>(LiveProbe.firstLiveUrl(address, refused)).reason)
        val down = { creds: app.improvedtv.core.xtream.XtreamCredentials ->
            XtreamClient(creds, HttpClient(MockEngine { respond("", HttpStatusCode.ServiceUnavailable) }))
        }
        assertEquals("Réponse inattendue du serveur : HTTP 503", assertIs<ProbeResult.Failed>(LiveProbe.firstLiveUrl(address, down)).reason)
    }

    @Test
    fun badAddressAndMissingCredentialsAreRefused() = runTest {
        assertIs<ProbeResult.Failed>(LiveProbe.firstLiveUrl("", client("")))
        assertIs<ProbeResult.Failed>(LiveProbe.firstLiveUrl("http://d.tld", client("")))
    }

    @Test
    fun errorsNeverShowCredentials() = runTest {
        val result = assertIs<ProbeResult.Failed>(LiveProbe.firstLiveUrl(address, client(""""m3u8"""", streams = "<html>moi secret</html>")))
        assertTrue("secret" !in result.reason && "moi" !in result.reason, result.reason)
    }

    private companion object {
        const val STREAMS = """[{"stream_id":11,"name":"UK| BBC One","category_id":"2"},{"stream_id":12,"name":"FR| TF1 FHD","category_id":"1"}]"""
    }
}
