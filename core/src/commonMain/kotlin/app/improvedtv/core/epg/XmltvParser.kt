package app.improvedtv.core.epg

import kotlinx.io.Source

data class XmltvProgramme(
    val channelId: String,
    val startEpochSeconds: Long,
    val stopEpochSeconds: Long,
    val title: String,
    val subTitle: String?,
    val description: String?,
    val category: String?,
    /** Faux si le guide ne donnait pas d'heure de fin valable (fin provisoire : début + 1 h, à préciser par le suivant). */
    val stopDeclared: Boolean = true,
)

/**
 * Lit un guide XMLTV en flux : seul le programme en cours de lecture est gardé en mémoire.
 * Pour le titre, le sous-titre, la description et la catégorie, la langue la mieux classée dans
 * [preferredLanguages] l'emporte, à défaut la première occurrence. Les autres éléments sont ignorés.
 */
class XmltvParser(private val preferredLanguages: List<String> = listOf("fr", "en")) {

    private class Localized(val language: String?, val text: String)

    /**
     * Appelle [onProgramme] pour chaque programme valide ; renvoie le nombre de programmes ignorés (invalides).
     * Lève XmltvException si le document n'est pas un guide XMLTV (pas d'élément racine « tv » : corps vide,
     * erreur JSON, page HTML…), s'il est tronqué ou mal formé. [checkpoint] est appelé régulièrement (tous les
     * 1 024 évènements, balises <channel> comprises) : il peut lever une exception pour interrompre la lecture.
     */
    fun parse(source: Source, checkpoint: () -> Unit = {}, onProgramme: (XmltvProgramme) -> Unit): Int {
        val reader = XmlPullReader(source)
        var events = 0
        var skipped = 0
        var sawRoot = false
        var attributes: Map<String, String>? = null // non nul : dans un <programme>
        val fields = mutableMapOf<String, MutableList<Localized>>()
        var field: String? = null
        var fieldLanguage: String? = null
        var nested = 0 // éléments ouverts dans le <programme> courant (hors programme)
        val text = StringBuilder()

        while (true) {
            if (++events and CHECKPOINT_MASK == 0) checkpoint()
            when (val event = reader.next()) {
                is XmlEvent.Start -> when {
                    event.name == "tv" && attributes == null -> sawRoot = true
                    event.name == "programme" && attributes == null -> {
                        attributes = event.attributes
                        fields.clear()
                        nested = 0
                        if (event.selfClosing) {
                            skipped++
                            attributes = null
                        }
                    }
                    attributes != null -> {
                        if (nested == 0 && event.name in FIELDS && !event.selfClosing) {
                            field = event.name
                            fieldLanguage = event.attributes["lang"]
                            text.clear()
                        }
                        if (!event.selfClosing) nested++
                    }
                }
                is XmlEvent.Text -> if (field != null && nested == 1) {
                    text.append(event.text)
                    if (text.length > MAX_FIELD_LENGTH) throw XmltvException("Guide XMLTV mal formé (champ de plus de $MAX_FIELD_LENGTH caractères)")
                }
                is XmlEvent.End -> when {
                    attributes == null -> Unit
                    event.name == "programme" && nested == 0 -> {
                        val programme = build(attributes, fields)
                        if (programme == null) skipped++ else onProgramme(programme)
                        attributes = null
                    }
                    else -> {
                        nested--
                        if (nested == 0 && field != null && event.name == field) {
                            val value = text.toString().trim()
                            if (value.isNotEmpty()) fields.getOrPut(event.name) { mutableListOf() } += Localized(fieldLanguage, value)
                            field = null
                        }
                    }
                }
                XmlEvent.EndOfDocument -> {
                    if (!sawRoot) throw XmltvException("Ce n'est pas un guide XMLTV (élément « tv » absent)")
                    return skipped
                }
            }
        }
    }

    private fun build(attributes: Map<String, String>, fields: Map<String, List<Localized>>): XmltvProgramme? {
        val channel = attributes["channel"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val start = attributes["start"]?.let(XmltvTime::parse) ?: return null
        val title = pick(fields["title"]) ?: return null
        val declaredStop = attributes["stop"]?.let(XmltvTime::parse)?.takeIf { it > start }
        val stop = declaredStop ?: (start + DEFAULT_DURATION_SECONDS)
        return XmltvProgramme(
            channel, start, stop, title, pick(fields["sub-title"]), pick(fields["desc"]), pick(fields["category"]),
            stopDeclared = declaredStop != null,
        )
    }

    private fun pick(values: List<Localized>?): String? {
        if (values.isNullOrEmpty()) return null
        for (language in preferredLanguages) {
            values.firstOrNull { it.language?.lowercase()?.startsWith(language) == true }?.let { return it.text }
        }
        return values.first().text
    }

    private companion object {
        val FIELDS = setOf("title", "sub-title", "desc", "category")
        const val DEFAULT_DURATION_SECONDS = 3_600L
        const val MAX_FIELD_LENGTH = 1 shl 20
        const val CHECKPOINT_MASK = 1_023
    }
}
