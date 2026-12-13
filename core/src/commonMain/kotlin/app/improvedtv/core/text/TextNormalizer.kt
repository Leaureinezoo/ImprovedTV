package app.improvedtv.core.text

/**
 * Normalisation commune à la recherche et au filtre des langues : minuscules, sans accents,
 * tout ce qui n'est ni lettre ni chiffre devient un espace. Code commun uniquement
 * (`java.text.Normalizer` n'existe pas sous tvOS) : table explicite pour l'alphabet latin.
 */
object TextNormalizer {
    private val replacements: Map<Char, String> = buildMap {
        fun map(chars: String, replacement: String) = chars.forEach { put(it, replacement) }
        map("àáâãäåāăą", "a")
        map("çćĉċč", "c")
        map("ďđð", "d")
        map("èéêëēĕėęě", "e")
        map("ĝğġģ", "g")
        map("ĥħ", "h")
        map("ìíîïĩīĭįı", "i")
        map("ĵ", "j")
        map("ķ", "k")
        map("ĺļľŀł", "l")
        map("ñńņňŉŋ", "n")
        map("òóôõöøōŏő", "o")
        map("ŕŗř", "r")
        map("śŝşšș", "s")
        map("ţťŧț", "t")
        map("ùúûüũūŭůűų", "u")
        map("ŵ", "w")
        map("ýÿŷ", "y")
        map("źżž", "z")
        map("œ", "oe")
        map("æ", "ae")
        map("ß", "ss")
        map("ĳ", "ij")
        map("þ", "th")
    }

    fun normalize(text: String): String {
        val out = StringBuilder(text.length)
        var pendingSpace = false
        for (ch in text) {
            val lower = ch.lowercaseChar()
            val replacement = replacements[lower]
            if (replacement != null) {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                pendingSpace = false
                out.append(replacement)
            } else if (lower.isLetterOrDigit()) {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                pendingSpace = false
                out.append(lower)
            } else {
                pendingSpace = true
            }
        }
        return out.toString()
    }

    fun tokens(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }
}
