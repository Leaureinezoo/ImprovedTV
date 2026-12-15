package app.improvedtv.core.language

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanguageDetectorTest {
    private fun d(name: String) = LanguageDetector.detect(name, LanguageRules.DEFAULT)

    @Test fun pipePrefix() = assertEquals("fr", d("FR | Généraliste"))
    @Test fun leadingPipe() = assertEquals("fr", d("|FR| NEWS"))
    @Test fun englishAliases() {
        assertEquals("en", d("UK| SPORTS"))
        assertEquals("en", d("[EN] KIDS"))
    }

    /** Retour du Pixel (15/12) : garder le français et les États-Unis, sans le Royaume-Uni. */
    @Test fun unitedStatesIsItsOwnLanguage() {
        assertEquals("us", d("US: ENTERTAINMENT"))
        assertEquals("us", d("USA | Netflix"))
        assertEquals("en", d("UK | Sky Cinema"))
    }
    @Test fun otherLanguage() = assertEquals("de", d("DE ★ SPORT"))
    @Test fun middleSegment() = assertEquals("fr", d("VOD - FR - Action"))
    @Test fun trailingCode() = assertEquals("fr", d("NETFLIX FR"))
    @Test fun longAliasAnywhere() = assertEquals("fr", d("Made in France"))
    @Test fun vostfrIsFrench() = assertEquals("fr", d("VOSTFR | Séries"))
    @Test fun quebecIsFrench() = assertEquals("fr", d("Québec | TVA"))
    @Test fun ambiguousCanadaIsUnknown() = assertNull(d("CA | Sports"))
    @Test fun noLanguageIsUnknown() = assertNull(d("4K UHD"))
    @Test fun shortWordInsideTitleIgnored() = assertNull(d("Live in Concert"))

    /** Un code court n'est reconnu qu'en majuscules : « De Funès » n'est pas de l'allemand. */
    @Test fun shortCodeMustBeUppercase() = assertNull(d("De Funès | Collection"))
}
