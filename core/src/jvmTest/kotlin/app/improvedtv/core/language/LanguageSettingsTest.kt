package app.improvedtv.core.language

import app.improvedtv.core.catalog.TestDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LanguageSettingsTest {
    private val t = TestDatabase()
    private val settings = LanguageSettings(t.db)

    @Test
    fun defaultsSeededOnce() {
        assertEquals(setOf("fr", "en", "us"), settings.keptLanguages())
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

    /** Base initialisée par les versions jusqu'à 0.2.0 : « US » et « USA » étaient de l'anglais. */
    private fun seedFirstRules(kept: List<String>) {
        val q = t.db.languageQueries
        listOf("en", "eng", "english", "uk", "gb", "us", "usa", "ie", "au", "nz").forEach { q.insertAlias("en", "Anglais", it) }
        q.insertAlias("fr", "Français", "fr")
        kept.forEach(q::insertKept)
        q.putSetting("language.seeded", "1")
    }

    @Test
    fun firstRulesAreUpgraded() {
        seedFirstRules(kept = listOf("fr", "en"))
        val s = LanguageSettings(t.db)
        assertEquals("us", s.rules().languageOf("us"))
        assertEquals("us", s.rules().languageOf("usa"))
        assertEquals("en", s.rules().languageOf("uk"))
        assertEquals(setOf("fr", "en", "us"), s.keptLanguages()) // rien ne disparaît à la mise à jour
        assertTrue(s.consumeReclassifyPending())
        assertFalse(s.consumeReclassifyPending())
    }

    @Test
    fun upgradeKeepsUnitedStatesHiddenIfEnglishWas() {
        seedFirstRules(kept = listOf("fr"))
        assertEquals(setOf("fr"), LanguageSettings(t.db).keptLanguages())
    }

    @Test
    fun freshInstallNeedsNoReclassify() {
        assertFalse(settings.consumeReclassifyPending())
    }

    /** La détection a changé (pays reconnus) : les catégories déjà enregistrées sont reclassées une fois. */
    @Test
    fun detectorChangeTriggersReclassifyOnce() {
        settings.keptLanguages() // installation à jour
        t.db.languageQueries.putSetting("language.detector", "2") // détection d'une version précédente
        val s = LanguageSettings(t.db)
        assertTrue(s.consumeReclassifyPending())
        assertFalse(s.consumeReclassifyPending())
    }

    @Test
    fun noLanguageCategoriesHiddenByDefault() {
        assertEquals(false, settings.noLanguageShown())
        settings.setNoLanguageShown(true)
        assertEquals(true, LanguageSettings(t.db).noLanguageShown())
    }

    @Test
    fun setAllKeptChecksAndUnchecksEverything() {
        settings.setAllKept(true)
        assertEquals(settings.rules().languages.map { it.code }.toSet(), settings.keptLanguages())
        settings.setAllKept(false)
        assertEquals(emptySet(), settings.keptLanguages())
    }

    @Test
    fun resetToDefaultsRestoresFrEnUsAndHidesNoLanguage() {
        settings.setKeptLanguages(setOf("de"))
        settings.setNoLanguageShown(true)
        settings.resetToDefaults()
        assertEquals(setOf("fr", "en", "us"), settings.keptLanguages())
        assertEquals(false, settings.noLanguageShown())
    }

    /** Version de détection 3 (pays ambigus reconnus) : reclassement une fois. */
    @Test
    fun detectorVersion3ReclassifiesOnce() {
        settings.keptLanguages()
        t.db.languageQueries.putSetting("language.detector", "2")
        val s = LanguageSettings(t.db)
        assertTrue(s.consumeReclassifyPending())
        assertFalse(s.consumeReclassifyPending())
    }
}
