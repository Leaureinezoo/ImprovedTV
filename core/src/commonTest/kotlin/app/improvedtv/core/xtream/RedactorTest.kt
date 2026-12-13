package app.improvedtv.core.xtream

import kotlin.test.Test
import kotlin.test.assertFalse

class RedactorTest {
    @Test
    fun redactsQueryAndPathAndEncodedForms() {
        val c = XtreamCredentials(XtreamServer("http://d"), "u@x", "p&q")
        val out = Redactor.redact("http://d/live/u%40x/p%26q/1.ts ?username=u@x&password=p&q", c)
        assertFalse("u@x" in out)
        assertFalse("p&q" in out)
        assertFalse("u%40x" in out)
        assertFalse("p%26q" in out)
    }
}
