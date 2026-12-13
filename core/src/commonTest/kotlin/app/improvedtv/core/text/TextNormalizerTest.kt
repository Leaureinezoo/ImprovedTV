package app.improvedtv.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

class TextNormalizerTest {
    @Test fun lowercasesAndStripsAccents() = assertEquals("ete francaise", TextNormalizer.normalize("Été Française"))
    @Test fun ligaturesAndEszett() = assertEquals("oeuvre aeon strasse", TextNormalizer.normalize("Œuvre Æon Straße"))
    @Test fun punctuationAndEmojiBecomeSpaces() = assertEquals("fr tf1 fhd", TextNormalizer.normalize("🇫🇷 FR| TF1+ FHD"))
    @Test fun digitsKept() = assertEquals("4k uhd 2024", TextNormalizer.normalize("4K-UHD (2024)"))
    @Test fun blankGivesEmpty() = assertEquals("", TextNormalizer.normalize("  ★ | "))
    @Test fun tokensSplit() = assertEquals(listOf("vod", "fr", "action"), TextNormalizer.tokens("VOD - FR - Action"))
}
