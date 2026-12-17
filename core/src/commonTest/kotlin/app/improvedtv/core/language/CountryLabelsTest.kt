package app.improvedtv.core.language

import kotlin.test.Test
import kotlin.test.assertEquals

/** Libellés des langues et des pays reconnus, partagés par Android et l'Apple TV. */
class CountryLabelsTest {
    @Test
    fun countriesByThreeOrTwoLetters() {
        assertEquals("Afghanistan", CountryLabels.label("pays:afg", emptyList()))
        assertEquals("Pakistan", CountryLabels.label("pays:pk", emptyList()))
        assertEquals("Allemagne", CountryLabels.label("pays:deu", emptyList()))
    }

    @Test
    fun specialCasesAndUnknownCodes() {
        assertEquals("Afrique", CountryLabels.label("pays:af", emptyList()))
        assertEquals("Royaume-Uni", CountryLabels.label("pays:uk", emptyList()))
        assertEquals("XYZ", CountryLabels.label("pays:xyz", emptyList()))
        assertEquals("zz", CountryLabels.label("zz", emptyList()))
    }

    @Test
    fun languagesKeepTheirLabel() {
        assertEquals("Français", CountryLabels.label("fr", listOf(Language("fr", "Français", emptySet()))))
    }
}
