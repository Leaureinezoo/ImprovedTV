package app.improvedtv.core.xtream

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class XtreamAddressTest {
    private fun parse(input: String) = XtreamAddressParser.parse(input)

    @Test
    fun bareDomainDefaultsToHttp() = assertEquals("http://domaine.tld", parse("domaine.tld")!!.server.baseUrl)

    @Test
    fun trimsLowercasesAndDropsTrailingSlash() =
        assertEquals("https://domaine.tld", parse("  HTTPS://Domaine.TLD/ ")!!.server.baseUrl)

    @Test
    fun keepsExplicitPort() = assertEquals("http://domaine.tld:8080", parse("http://domaine.tld:8080")!!.server.baseUrl)

    @Test
    fun extractsCredentialsFromPlaylistUrl() {
        val p = parse("http://domaine.tld/get.php?username=u&password=p&type=m3u_plus&output=ts")!!
        assertEquals(ParsedAddress(XtreamServer("http://domaine.tld"), "u", "p"), p)
    }

    @Test
    fun decodesEncodedCredentials() {
        val p = parse("http://domaine.tld/player_api.php?username=u%40x&password=p%26q")!!
        assertEquals("u@x", p.username)
        assertEquals("p&q", p.password)
    }

    @Test
    fun plainServerHasNoCredentials() = assertNull(parse("http://domaine.tld")!!.username)

    @Test
    fun rejectsGarbage() {
        assertNull(parse(""))
        assertNull(parse("   "))
        assertNull(parse("ht!tp://::"))
    }

    @Test
    fun credentialsToStringIsRedacted() {
        val s = XtreamCredentials(XtreamServer("http://d"), "moi", "secret").toString()
        assertFalse("moi" in s)
        assertFalse("secret" in s)
    }

    @Test
    fun parsedAddressToStringIsRedacted() {
        val s = parse("http://d.tld/get.php?username=moi&password=secret").toString()
        assertFalse("moi" in s)
        assertFalse("secret" in s)
    }
}
