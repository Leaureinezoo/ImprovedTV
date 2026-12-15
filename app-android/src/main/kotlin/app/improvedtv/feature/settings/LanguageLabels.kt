package app.improvedtv.feature.settings

import app.improvedtv.core.language.Language
import java.util.Locale

/** Libellés lisibles des langues (« Français ») et des pays reconnus (« pays:afg » → « Afghanistan »). */
object LanguageLabels {
    private const val COUNTRY = "pays:"

    // « AF » dans les noms de catégories désigne presque toujours l'Afrique, pas l'Afghanistan (AFG).
    private val SPECIAL = mapOf("af" to "Afrique", "uk" to "Royaume-Uni", "ir" to "Iran")

    private val iso3ToIso2: Map<String, String> by lazy {
        Locale.getISOCountries().associateBy { Locale.Builder().setRegion(it).build().isO3Country.lowercase() }
    }

    fun label(code: String, languages: List<Language>): String {
        languages.firstOrNull { it.code == code }?.let { return it.label }
        if (!code.startsWith(COUNTRY)) return code
        val country = code.removePrefix(COUNTRY)
        SPECIAL[country]?.let { return it }
        val iso2 = if (country.length == 2) country.uppercase() else iso3ToIso2[country]
        val name = iso2?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.FRENCH) }
        return if (name.isNullOrBlank() || name == iso2) country.uppercase() else name
    }
}
