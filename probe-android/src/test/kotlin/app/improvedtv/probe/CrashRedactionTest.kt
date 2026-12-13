package app.improvedtv.probe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class CrashRedactionTest {
    @Test fun masksQueryCredentials() =
        assertEquals("GET http://d/player_api.php?username=***&password=***&action=x",
            redactSecrets("GET http://d/player_api.php?username=moi&password=secret&action=x"))

    @Test fun masksStreamPathCredentials() {
        val out = redactSecrets("failed http://d.tld/live/moi/secret/12.ts and /movie/moi/secret/9.mkv")
        assertFalse("moi" in out)
        assertFalse("secret" in out)
        assertEquals("failed http://d.tld/live/***/***/12.ts and /movie/***/***/9.mkv", out)
    }

    @Test fun leavesOrdinaryTextAlone() =
        assertEquals("java.lang.IllegalStateException: boom", redactSecrets("java.lang.IllegalStateException: boom"))
}
