package app.improvedtv.feature.settings

import app.improvedtv.core.language.CountryLabels
import app.improvedtv.core.language.Language

/** Libellés lisibles des langues et des pays reconnus (table du cœur, partagée avec l'Apple TV). */
object LanguageLabels {
    fun label(code: String, languages: List<Language>): String = CountryLabels.label(code, languages)
}
