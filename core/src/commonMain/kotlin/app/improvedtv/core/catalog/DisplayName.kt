package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageRules
import app.improvedtv.core.text.TextNormalizer

/** Nom affiché d'une chaîne (« TF1 ») et badge de qualité éventuel (« FHD »), tirés du nom brut du fournisseur. */
data class DisplayName(val title: String, val quality: String?)

/**
 * Nettoyage des noms (spec 1c) : « FR| TF1 FHD » devient « TF1 » + badge « FHD ».
 * 1. Le premier segment est retiré s'il est un marqueur de langue reconnu (même règle que la détection des catégories :
 *    un alias de 3 lettres ou moins n'est reconnu qu'en majuscules), ainsi qu'un drapeau en tête.
 * 2. Les jetons de qualité en fin de nom sont retirés ; le badge est la meilleure résolution trouvée,
 *    à défaut le dernier jeton technique (HEVC, HDR…).
 * 3. Si plus rien ne reste, on garde le nom tel quel, sans badge.
 */
object DisplayNames {
    private const val SEPARATORS = "|[]():"
    private const val SHORT_ALIAS = 3
    private val RESOLUTION_RANK = mapOf("4K" to 4, "UHD" to 4, "FHD" to 3, "HD" to 2, "SD" to 1)
    private val TECHNICAL = setOf("HEVC", "H265", "H.265", "HDR")

    fun clean(raw: String, rules: LanguageRules): DisplayName {
        val withoutMarker = stripLanguageMarker(raw, rules)
        val words = withoutMarker.split(' ').filter { it.isNotEmpty() }.toMutableList()
        val removed = mutableListOf<String>()
        while (words.isNotEmpty() && isQualityToken(words.last())) removed += words.removeAt(words.lastIndex).uppercase()
        if (words.isEmpty()) return DisplayName(withoutMarker.ifEmpty { raw.trim() }, null)
        val badge = removed.maxByOrNull { RESOLUTION_RANK[it] ?: 0 }?.takeIf { RESOLUTION_RANK.containsKey(it) }
            ?: removed.firstOrNull()
        return DisplayName(words.joinToString(" "), badge)
    }

    private fun isQualityToken(word: String): Boolean {
        val upper = word.uppercase()
        return upper in RESOLUTION_RANK || upper in TECHNICAL
    }

    /** Retire un drapeau et un marqueur de langue de tête (« 🇫🇷 FR | », « |FR| », « UK: »), sinon renvoie le nom épuré. */
    private fun stripLanguageMarker(raw: String, rules: LanguageRules): String {
        var i = skipFlagsAndSpaces(raw, 0)
        while (i < raw.length && raw[i] in SEPARATORS) i = skipFlagsAndSpaces(raw, i + 1)
        val end = raw.indexOfAny(SEPARATORS.toCharArray(), i)
        if (end < 0) return raw.trim()
        val marker = raw.substring(i, end).trim()
        if (!isLanguageMarker(marker, rules)) return raw.trim()
        var rest = end
        while (rest < raw.length && (raw[rest] in SEPARATORS || raw[rest].isWhitespace())) rest++
        return raw.substring(rest).trim()
    }

    private fun isLanguageMarker(word: String, rules: LanguageRules): Boolean {
        if (word.isEmpty() || word.any { !it.isLetter() }) return false
        val normalized = TextNormalizer.normalize(word)
        if (rules.languageOf(normalized) == null) return false
        return normalized.length > SHORT_ALIAS || word == word.uppercase()
    }

    /** Saute espaces et indicateurs régionaux (drapeaux, U+1F1E6..U+1F1FF : paires de substitution 🇦..\uDDFF). */
    private fun skipFlagsAndSpaces(s: String, from: Int): Int {
        var i = from
        while (i < s.length) {
            i = when {
                s[i].isWhitespace() -> i + 1
                s[i] == '\uD83C' && i + 1 < s.length && s[i + 1] in '\uDDE6'..'\uDDFF' -> i + 2
                else -> return i
            }
        }
        return i
    }
}
