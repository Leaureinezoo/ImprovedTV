package app.improvedtv.core.language

import app.improvedtv.core.text.TextNormalizer

/**
 * Déduit la langue d'une catégorie à partir de son nom (« FR | Généraliste », « UK| SPORTS », « NETFLIX FR »…).
 * Règles, dans l'ordre, sur les segments séparés par | [ ] ( ) : - ★ • / , :
 * 1. premier mot du premier segment non vide ; 2. dernier mot de ce segment (s'il en a au moins 2) ;
 * 3. segment réduit à un seul mot ; 4. n'importe quel mot qui est un alias d'au moins 4 lettres ;
 * 5. à défaut, code de pays officiel en tête (langue « pays:xxx », jamais gardée d'office).
 * Un alias court (≤ 3 lettres) n'est reconnu que s'il est écrit en MAJUSCULES : « De Funès » n'est pas de l'allemand.
 */
object LanguageDetector {
    private const val SEPARATORS = "|[]():-★•/,"
    private const val LONG_ALIAS = 4

    private class Word(val raw: String) {
        val normalized: String = TextNormalizer.normalize(raw)
        val isUppercase: Boolean = raw.any { it.isLetter() } && raw == raw.uppercase()
    }

    fun detect(categoryName: String, rules: LanguageRules): String? {
        val segments = splitSegments(categoryName).map(::words).filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null

        fun match(word: Word): String? {
            val code = rules.languageOf(word.normalized) ?: return null
            return if (word.normalized.length >= LONG_ALIAS || word.isUppercase) code else null
        }

        val first = segments.first()
        match(first.first())?.let { return it }
        if (first.size >= 2) match(first.last())?.let { return it }
        segments.filter { it.size == 1 }.firstNotNullOfOrNull { match(it.single()) }?.let { return it }
        segments.flatten()
            .filter { it.normalized.length >= LONG_ALIAS }
            .firstNotNullOfOrNull { rules.languageOf(it.normalized) }
            ?.let { return it }
        // 5. sinon, un code de pays officiel en MAJUSCULES en tête : pays identifié (« AFG| AFGANISTAN »).
        return first.first().takeIf { it.isUppercase }?.let { CountryCodes.languageOf(it.raw) }
    }

    private fun splitSegments(name: String): List<String> {
        val segments = mutableListOf<String>()
        val current = StringBuilder()
        for (ch in name) {
            if (ch in SEPARATORS) {
                segments += current.toString()
                current.clear()
            } else {
                current.append(ch)
            }
        }
        segments += current.toString()
        return segments
    }

    private fun words(segment: String): List<Word> {
        val result = mutableListOf<Word>()
        val current = StringBuilder()
        for (ch in segment) {
            if (ch.isLetterOrDigit()) {
                current.append(ch)
            } else if (current.isNotEmpty()) {
                result += Word(current.toString())
                current.clear()
            }
        }
        if (current.isNotEmpty()) result += Word(current.toString())
        return result.filter { it.normalized.isNotEmpty() }
    }
}
