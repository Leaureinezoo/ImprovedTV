package app.improvedtv.core.language

import app.improvedtv.core.text.TextNormalizer

/** Une langue et les marqueurs (alias normalisés) qui la désignent dans les noms de catégories. */
data class Language(val code: String, val label: String, val aliases: Set<String>)

/** Règles de reconnaissance des langues : ce sont des données, modifiables par l'utilisateur (voir LanguageSettings). */
data class LanguageRules(val languages: List<Language>) {
    private val index: Map<String, String> by lazy {
        buildMap { for (language in languages) for (alias in language.aliases) put(alias, language.code) }
    }

    /** Code de la langue désignée par cet alias (déjà normalisé), ou null. */
    fun languageOf(alias: String): String? = index[alias]

    companion object {
        private fun lang(code: String, label: String, vararg aliases: String) =
            Language(code, label, aliases.map(TextNormalizer::normalize).toSet())

        /**
         * Point de départ. Volontairement absents (donc « à trier ») : CA (français ou anglais), BE, CH,
         * AF/AFRICA, MULTI. « NO » (Norvège) est exclu : trop souvent un mot anglais.
         */
        val DEFAULT = LanguageRules(
            listOf(
                lang("fr", "Français", "fr", "fra", "fre", "france", "francais", "french", "vf", "vff", "vfq", "vostfr", "quebec", "qc"),
                lang("en", "Anglais", "en", "eng", "english", "uk", "gb", "ie", "au", "nz"),
                // À part de l'anglais (retour du Pixel, 15/12) : garder les États-Unis sans le Royaume-Uni.
                lang("us", "États-Unis", "us", "usa", "american"),
                lang("de", "Allemand", "de", "ger", "deu", "germany", "deutsch", "allemagne"),
                lang("it", "Italien", "it", "ita", "italia", "italy"),
                lang("es", "Espagnol", "es", "esp", "spa", "spain", "espana", "latino"),
                lang("pt", "Portugais", "pt", "por", "portugal", "br", "brazil", "brasil"),
                lang("ar", "Arabe", "ar", "ara", "arab", "arabic"),
                lang("tr", "Turc", "tr", "tur", "turkey", "turkiye"),
                lang("nl", "Néerlandais", "nl", "ned", "dutch"),
                lang("pl", "Polonais", "pl", "pol", "polska"),
                lang("ru", "Russe", "ru", "rus", "russia"),
                lang("in", "Indien", "india", "hindi"),
                lang("gr", "Grec", "gr", "greece"),
                lang("ro", "Roumain", "ro", "romania"),
                lang("al", "Albanais", "al", "alb", "albania"),
                lang("exyu", "Ex-Yougoslavie", "exyu", "balkan"),
                lang("se", "Suédois", "se", "swe", "sweden"),
                lang("no", "Norvégien", "nor", "norway", "norge"),
                lang("dk", "Danois", "dk", "den", "denmark"),
                lang("fi", "Finnois", "fi", "fin", "finland"),
            ),
        )
    }
}
