package app.improvedtv.core.epg

import kotlinx.io.EOFException
import kotlinx.io.Source
import kotlinx.io.readCodePointValue

class XmltvException(message: String) : Exception(message)

internal sealed interface XmlEvent {
    data class Start(val name: String, val attributes: Map<String, String>, val selfClosing: Boolean) : XmlEvent
    data class End(val name: String) : XmlEvent
    data class Text(val text: String) : XmlEvent
    data object EndOfDocument : XmlEvent
}

/**
 * Lecteur XML minimal, en flux, limité à ce qu'il faut pour XMLTV : éléments, attributs (guillemets simples
 * ou doubles), texte, entités (nommées et numériques), CDATA ; prologue, commentaires et DOCTYPE ignorés.
 * Ne garde en mémoire que l'élément ou le texte en cours, dans la limite de [MAX_TOKEN_LENGTH] caractères par jeton
 * (au-delà : XmltvException, jamais un manque de mémoire). Une fin de fichier au milieu d'une balise, d'un caractère
 * ou avec des éléments encore ouverts lève une [XmltvException] (document tronqué). Un « & » qui ne commence pas
 * une entité est gardé tel quel (défaut fréquent des guides réels).
 */
internal class XmlPullReader(private val source: Source) {
    private var pushedBack = NONE
    private var depth = 0
    private var started = false

    fun next(): XmlEvent {
        while (true) {
            val c = read()
            if (c == EOF) {
                if (depth > 0) throw XmltvException("Guide XMLTV tronqué (fin de fichier dans un élément)")
                return XmlEvent.EndOfDocument
            }
            if (!started) {
                started = true
                if (c == BOM) continue
            }
            if (c != '<'.code) {
                unread(c)
                return XmlEvent.Text(readText())
            }
            when (val d = readOrFail()) {
                '?'.code -> skipUntil("?>")
                '!'.code -> {
                    val e = readOrFail()
                    if (e == '-'.code) {
                        expect('-'.code)
                        skipUntil("-->")
                    } else if (e == '['.code) {
                        expectWord("CDATA[")
                        return XmlEvent.Text(readUntil("]]>"))
                    } else {
                        skipDeclaration()
                    }
                }
                '/'.code -> {
                    val name = readName(readOrFail())
                    skipSpaces()
                    expect('>'.code)
                    depth--
                    return XmlEvent.End(name)
                }
                else -> return readStartTag(d)
            }
        }
    }

    private fun readStartTag(first: Int): XmlEvent.Start {
        val name = readName(first)
        val attributes = mutableMapOf<String, String>()
        while (true) {
            skipSpaces()
            when (val c = readOrFail()) {
                '>'.code -> {
                    depth++
                    return XmlEvent.Start(name, attributes, selfClosing = false)
                }
                '/'.code -> {
                    expect('>'.code)
                    return XmlEvent.Start(name, attributes, selfClosing = true)
                }
                else -> {
                    val attribute = readName(c)
                    skipSpaces()
                    expect('='.code)
                    skipSpaces()
                    val quote = readOrFail()
                    if (quote != '"'.code && quote != '\''.code) throw XmltvException("Attribut XML mal formé : $attribute")
                    attributes[attribute] = readQuoted(quote)
                }
            }
        }
    }

    private fun readText(): String {
        val out = StringBuilder()
        while (true) {
            val c = read()
            if (c == EOF || c == '<'.code) {
                unread(c)
                return out.toString()
            }
            if (c == '&'.code) out.append(readEntity()) else out.appendCodePoint(c)
            checkLength(out)
        }
    }

    private fun readQuoted(quote: Int): String {
        val out = StringBuilder()
        while (true) {
            val c = readOrFail()
            if (c == quote) return out.toString()
            if (c == '&'.code) out.append(readEntity()) else out.appendCodePoint(c)
            checkLength(out)
        }
    }

    /**
     * Après « & » : décode jusqu'au « ; ». Si un caractère qui ne peut pas faire partie d'un nom d'entité arrive
     * avant (« Q&A< », « A&E" »), le « & » était littéral : on le garde et on rend ce caractère au flux.
     * Une entité inconnue est gardée telle quelle.
     */
    private fun readEntity(): String {
        val name = StringBuilder()
        while (true) {
            val c = read()
            if (c == ';'.code) break
            if (c == EOF || !isEntityChar(c) || name.length >= MAX_ENTITY_LENGTH) {
                unread(c)
                return "&$name"
            }
            name.appendCodePoint(c)
        }
        val entity = name.toString()
        return when {
            entity == "amp" -> "&"
            entity == "lt" -> "<"
            entity == "gt" -> ">"
            entity == "quot" -> "\""
            entity == "apos" -> "'"
            entity.startsWith("#x") || entity.startsWith("#X") -> entity.substring(2).toIntOrNull(16)?.let(::codePointToString) ?: "&$entity;"
            entity.startsWith("#") -> entity.substring(1).toIntOrNull()?.let(::codePointToString) ?: "&$entity;"
            else -> "&$entity;"
        }
    }

    private fun readName(first: Int): String {
        val out = StringBuilder()
        var c = first
        while (c != EOF && !isSpace(c) && c != '>'.code && c != '/'.code && c != '='.code) {
            out.appendCodePoint(c)
            checkLength(out)
            c = read()
        }
        if (c == EOF) throw truncated()
        unread(c)
        if (out.isEmpty()) throw XmltvException("Nom XML vide")
        return out.toString()
    }

    private fun readUntil(terminator: String): String {
        val out = StringBuilder()
        while (!out.endsWith(terminator)) {
            out.appendCodePoint(readOrFail())
            checkLength(out)
        }
        return out.substring(0, out.length - terminator.length)
    }

    private fun skipUntil(terminator: String) {
        val window = StringBuilder()
        while (!window.endsWith(terminator)) {
            window.appendCodePoint(readOrFail())
            if (window.length > terminator.length * 4) window.deleteRange(0, window.length - terminator.length)
        }
    }

    /** `<!DOCTYPE …>` (avec un éventuel sous-ensemble interne entre crochets). */
    private fun skipDeclaration() {
        var brackets = 0
        while (true) {
            when (readOrFail()) {
                '['.code -> brackets++
                ']'.code -> brackets--
                '>'.code -> if (brackets <= 0) return
            }
        }
    }

    private fun skipSpaces() {
        var c = read()
        while (c != EOF && isSpace(c)) c = read()
        unread(c)
    }

    private fun expect(expected: Int) {
        if (readOrFail() != expected) throw XmltvException("XML mal formé : « ${codePointToString(expected)} » attendu")
    }

    private fun expectWord(word: String) = word.forEach { expect(it.code) }

    private fun read(): Int {
        if (pushedBack != NONE) {
            val c = pushedBack
            pushedBack = NONE
            return c
        }
        if (source.exhausted()) return EOF
        return try {
            source.readCodePointValue()
        } catch (e: EOFException) {
            throw XmltvException("Guide XMLTV tronqué (fin de fichier au milieu d'un caractère)")
        }
    }

    private fun readOrFail(): Int = read().also { if (it == EOF) throw truncated() }

    private fun unread(c: Int) {
        pushedBack = c
    }

    private fun truncated() = XmltvException("Guide XMLTV tronqué (fin de fichier dans une balise)")

    private fun isEntityChar(c: Int) =
        c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c == '#'.code

    private fun checkLength(out: StringBuilder) {
        if (out.length > MAX_TOKEN_LENGTH) throw XmltvException("Guide XMLTV mal formé (élément de plus de $MAX_TOKEN_LENGTH caractères)")
    }

    private fun isSpace(c: Int) = c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code

    private fun StringBuilder.appendCodePoint(c: Int): StringBuilder = append(codePointToString(c))

    private companion object {
        const val EOF = -1
        const val NONE = -2
        const val BOM = 0xFEFF
        const val MAX_ENTITY_LENGTH = 10
        const val MAX_TOKEN_LENGTH = 1 shl 20 // 1 Mi caractères

        fun codePointToString(c: Int): String =
            if (c < 0x10000) {
                c.toChar().toString()
            } else {
                val v = c - 0x10000
                charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
            }
    }
}
