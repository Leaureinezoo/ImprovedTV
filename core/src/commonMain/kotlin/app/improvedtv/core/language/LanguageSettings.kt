package app.improvedtv.core.language

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.text.TextNormalizer

/**
 * Règles de langue et langues gardées, stockées en base : modifiables par l'utilisateur sans recompiler.
 * Initialisées une seule fois depuis LanguageRules.DEFAULT (les retraits de l'utilisateur sont respectés).
 */
class LanguageSettings(private val db: ImprovedTVDatabase) {
    private val q = db.languageQueries

    fun rules(): LanguageRules {
        ensureSeeded()
        val languages = q.allAliases().executeAsList()
            .groupBy { it.code }
            .map { (code, rows) -> Language(code, rows.first().label, rows.map { it.alias }.toSet()) }
        return LanguageRules(languages)
    }

    fun keptLanguages(): Set<String> {
        ensureSeeded()
        return q.keptLanguages().executeAsList().toSet()
    }

    fun setKeptLanguages(codes: Set<String>) {
        ensureSeeded()
        db.transaction {
            q.clearKept()
            codes.forEach(q::insertKept)
        }
    }

    /** Ajoute un alias (normalisé) ; crée la langue si elle n'existe pas encore (libellé = code). */
    fun addAlias(code: String, alias: String) {
        ensureSeeded()
        val normalized = TextNormalizer.normalize(alias)
        if (normalized.isEmpty()) return
        val label = q.labelOf(code).executeAsOneOrNull() ?: code
        q.insertAlias(code, label, normalized)
    }

    fun removeAlias(code: String, alias: String) {
        ensureSeeded()
        q.deleteAlias(code, TextNormalizer.normalize(alias))
    }

    /** Révision du 15/12 : catégories sans langue montrées ou cachées (cachées par défaut). */
    fun noLanguageShown(): Boolean = q.getSetting(NO_LANGUAGE_KEY).executeAsOneOrNull() == "1"

    fun setNoLanguageShown(shown: Boolean) = q.putSetting(NO_LANGUAGE_KEY, if (shown) "1" else "0")

    /** « Tout cocher » / « Tout décocher » : toutes les langues des règles, ou aucune. */
    fun setAllKept(all: Boolean) = setKeptLanguages(if (all) rules().languages.map { it.code }.toSet() else emptySet())

    /** « Revenir aux langues par défaut » : français, anglais, États-Unis ; catégories sans langue cachées. */
    fun resetToDefaults() {
        setKeptLanguages(DEFAULT_KEPT.toSet())
        setNoLanguageShown(false)
    }

    /**
     * Les langues ont changé de règles depuis la dernière ouverture : la langue des catégories déjà enregistrées doit
     * être recalculée (CategoryFilter.reclassify). Vrai une seule fois.
     */
    fun consumeReclassifyPending(): Boolean {
        ensureSeeded()
        val rulesChanged = q.getSetting(RECLASSIFY_KEY).executeAsOneOrNull() == "1"
        val detectorChanged = q.getSetting(DETECTOR_KEY).executeAsOneOrNull() != DETECTOR_VERSION
        if (!rulesChanged && !detectorChanged) return false
        db.transaction {
            q.putSetting(RECLASSIFY_KEY, "0")
            q.putSetting(DETECTOR_KEY, DETECTOR_VERSION)
        }
        return true
    }

    private fun ensureSeeded() {
        when (q.getSetting(SEEDED_KEY).executeAsOneOrNull()) {
            SEED_VERSION -> return
            null -> db.transaction {
                for (language in LanguageRules.DEFAULT.languages) {
                    for (alias in language.aliases) q.insertAlias(language.code, language.label, alias)
                }
                DEFAULT_KEPT.forEach(q::insertKept)
                q.putSetting(SEEDED_KEY, SEED_VERSION)
                q.putSetting(DETECTOR_KEY, DETECTOR_VERSION)
            }
            "1" -> upgradeFromFirstRules()
        }
    }

    /**
     * Règles des versions jusqu'à 0.2.0 : « US », « USA » étaient de l'anglais. Les États-Unis deviennent une langue
     * à part ; s'ils étaient gardés (avec l'anglais), ils le restent : rien ne disparaît à la mise à jour.
     */
    private fun upgradeFromFirstRules() = db.transaction {
        val keptEnglish = "en" in q.keptLanguages().executeAsList()
        val us = LanguageRules.DEFAULT.languages.first { it.code == "us" }
        for (alias in us.aliases) {
            q.deleteAlias("en", alias)
            q.insertAlias(us.code, us.label, alias)
        }
        if (keptEnglish) q.insertKept(us.code)
        q.putSetting(SEEDED_KEY, SEED_VERSION)
        q.putSetting(RECLASSIFY_KEY, "1")
    }

    private companion object {
        const val SEEDED_KEY = "language.seeded"
        const val RECLASSIFY_KEY = "language.reclassify"
        const val SEED_VERSION = "2"
        /** Version de LanguageDetector : 2 = codes de pays reconnus ; 3 = BE, CH, CA, LU, AF aussi (15/12). */
        const val DETECTOR_KEY = "language.detector"
        const val DETECTOR_VERSION = "3"
        const val NO_LANGUAGE_KEY = "language.noLanguageShown"
        val DEFAULT_KEPT = listOf("fr", "en", "us")
    }
}
