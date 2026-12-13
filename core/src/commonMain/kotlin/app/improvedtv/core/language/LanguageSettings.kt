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

    private fun ensureSeeded() {
        if (q.getSetting(SEEDED_KEY).executeAsOneOrNull() != null) return
        db.transaction {
            for (language in LanguageRules.DEFAULT.languages) {
                for (alias in language.aliases) q.insertAlias(language.code, language.label, alias)
            }
            DEFAULT_KEPT.forEach(q::insertKept)
            q.putSetting(SEEDED_KEY, "1")
        }
    }

    private companion object {
        const val SEEDED_KEY = "language.seeded"
        val DEFAULT_KEPT = listOf("fr", "en")
    }
}
