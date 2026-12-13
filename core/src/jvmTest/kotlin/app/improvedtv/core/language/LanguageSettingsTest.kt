package app.improvedtv.core.language

import app.improvedtv.core.catalog.TestDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanguageSettingsTest {
    private val t = TestDatabase()
    private val settings = LanguageSettings(t.db)

    @Test
    fun defaultsSeededOnce() {
        assertEquals(setOf("fr", "en"), settings.keptLanguages())
        assertEquals("fr", settings.rules().languageOf("vostfr"))
        settings.removeAlias("fr", "vostfr")
        assertNull(LanguageSettings(t.db).rules().languageOf("vostfr")) // pas de ré-initialisation
    }

    @Test
    fun aliasIsNormalized() {
        settings.addAlias("fr", "Belgique FR")
        assertEquals("fr", settings.rules().languageOf("belgique fr"))
    }

    @Test
    fun keptLanguagesPersisted() {
        settings.setKeptLanguages(setOf("fr", "de"))
        assertEquals(setOf("fr", "de"), LanguageSettings(t.db).keptLanguages())
    }

    @Test
    fun newLanguageCanBeCreatedByAlias() {
        settings.addAlias("kr", "Korea")
        assertEquals("kr", settings.rules().languageOf("korea"))
    }
}
