package app.improvedtv.core.xtream

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Apple TV : AVPlayer ne lit que le M3U8 pour le direct (étape 1, tâche 2). */
class AppleLiveFormatTest {
    @Test
    fun appleLiveFormatNeedsM3u8() {
        assertEquals(OutputFormat.M3U8, appleLiveFormat(setOf(OutputFormat.M3U8, OutputFormat.TS)))
        assertNull(appleLiveFormat(setOf(OutputFormat.TS)))
        assertEquals(OutputFormat.M3U8, appleLiveFormat(emptySet())) // fournisseur qui ne renseigne pas le champ
    }
}
