package app.improvedtv.core.epg

import kotlinx.io.Buffer
import kotlinx.io.writeString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class XmltvParserTest {
    private fun buffer(xml: String) = Buffer().apply { writeString(xml) }

    private fun parseAll(xml: String): List<XmltvProgramme> {
        val out = mutableListOf<XmltvProgramme>()
        XmltvParser().parse(buffer(xml)) { out += it }
        return out
    }

    private fun programme(inner: String) = """<programme start="20261213200000 +0100" channel="c">$inner</programme>"""
    private fun prog(inner: String) = "<tv>${programme(inner)}</tv>"

    @Test
    fun parsesBasicProgramme() {
        val p = parseAll(
            """<tv><programme start="20261213200000 +0100" stop="20261213210000 +0100" channel="tf1.fr">
            <title>Le JT</title><desc>Infos</desc><category>News</category></programme></tv>""",
        ).single()
        assertEquals(XmltvProgramme("tf1.fr", 1797188400, 1797192000, "Le JT", null, "Infos", "News"), p)
    }

    @Test
    fun prefersFrenchThenEnglish() = assertEquals(
        "Titre FR",
        parseAll(prog("""<title lang="de">DE</title><title lang="en">EN</title><title lang="fr">Titre FR</title>""")).single().title,
    )

    @Test
    fun englishWhenNoFrench() = assertEquals(
        "EN",
        parseAll(prog("""<title lang="de">DE</title><title lang="en">EN</title>""")).single().title,
    )

    @Test
    fun decodesEntitiesAndCdata() = assertEquals(
        "Tom & Jerry é 😀 <3",
        parseAll(prog("<title>Tom &amp; Jerry &#233; &#x1F600; <![CDATA[<3]]></title>")).single().title,
    )

    @Test
    fun skipsUnknownNestedElements() = assertEquals(
        "T",
        parseAll(prog("""<credits><actor role="x">A</actor></credits><icon src="i"/><title>T</title><rating><value>12</value></rating>""")).single().title,
    )

    @Test
    fun missingStopDefaultsToOneHour() = assertEquals(
        1797188400L + 3600,
        parseAll("""<tv><programme start="20261213200000 +0100" channel="c"><title>T</title></programme></tv>""").single().stopEpochSeconds,
    )

    @Test
    fun invalidProgrammeSkippedAndCounted() {
        var count = 0
        val skipped = XmltvParser().parse(
            buffer("""<tv><programme start="nope" channel="c"><title>T</title></programme>${programme("<title>OK</title>")}</tv>"""),
        ) { count++ }
        assertEquals(1, count)
        assertEquals(1, skipped)
    }

    @Test
    fun toleratesBomDoctypeCommentsAndSingleQuotes() = assertEquals(
        "T",
        parseAll(
            "﻿<?xml version='1.0' encoding='UTF-8'?><!DOCTYPE tv SYSTEM \"xmltv.dtd\"><!-- c --><tv>" +
                "<programme start='20261213200000 +0100' channel='c'><title>T</title></programme></tv>",
        ).single().title,
    )

    @Test
    fun channelElementsIgnored() = assertEquals(
        1,
        parseAll("""<tv><channel id="c"><display-name>C</display-name></channel>${programme("<title>T</title>")}</tv>""").size,
    )

    @Test
    fun truncatedDocumentThrows() {
        assertFailsWith<XmltvException> { parseAll("""<tv><programme start="20261213200000 +0100" channel="c"><title>T""") }
    }

    @Test
    fun truncatedInsideTagThrows() {
        assertFailsWith<XmltvException> { parseAll("""<tv><programme start="2026121320""") }
    }

    // ---- Revue finale 1b ----

    /** I2 : un « & » non échappé (fréquent chez les fournisseurs) ne doit pas faire rejeter tout le guide. */
    @Test
    fun unescapedAmpersandNearMarkupIsLiteral() {
        val all = parseAll("<tv>${programme("<title>T</title><desc>Q&A</desc>")}${programme("<title>U</title>")}</tv>")
        assertEquals(listOf("T", "U"), all.map { it.title })
        assertEquals("Q&A", all.first().description)
    }

    @Test
    fun unescapedAmpersandInAttribute() = assertEquals(
        "A&E",
        parseAll("""<tv><programme start="20261213200000 +0100" channel="A&E"><title>T</title></programme></tv>""").single().channelId,
    )

    /** I1 : un corps qui n'est pas un guide XMLTV (vide, JSON d'erreur, page HTML) est une erreur, pas un guide vide. */
    @Test
    fun notAnXmltvDocumentThrows() {
        for (body in listOf("", """{"user_info":{"auth":0}}""", "<html><body>Erreur</body></html>")) {
            assertFailsWith<XmltvException>(body) { parseAll(body) }
        }
    }

    @Test
    fun emptyGuideIsValid() = assertEquals(0, parseAll("<tv></tv>").size)

    /** I5 : un élément démesuré (fichier malformé) donne une XmltvException, jamais un manque de mémoire. */
    @Test
    fun hugeUnclosedCdataThrowsXmltvException() {
        assertFailsWith<XmltvException> { parseAll(prog("<title><![CDATA[" + "x".repeat(3_000_000))) }
    }

    @Test
    fun hugeTextThrowsXmltvException() {
        assertFailsWith<XmltvException> { parseAll(prog("<title>" + "x".repeat(3_000_000) + "</title>")) }
    }

    /** M1 : fin de fichier au milieu d'un caractère accentué = guide tronqué (XmltvException). */
    @Test
    fun truncatedMultiByteCharacterThrowsXmltvException() {
        val bytes = """<tv><programme start="20261213200000 +0100" channel="c"><title>Caf""".encodeToByteArray() + byteArrayOf(0xC3.toByte())
        assertFailsWith<XmltvException> { XmltvParser().parse(Buffer().apply { write(bytes) }) {} }
    }

    /** Phase 1c-2 : le guide doit savoir si l'heure de fin était donnée, pour la déduire du programme suivant. */
    @Test
    fun stopDeclaredOnlyWhenGiven() {
        val missing = parseAll(prog("<title>A</title>")).single()
        kotlin.test.assertFalse(missing.stopDeclared)
        val given = parseAll("""<tv><programme start="20261213200000 +0100" stop="20261213210000 +0100" channel="c"><title>B</title></programme></tv>""").single()
        kotlin.test.assertTrue(given.stopDeclared)
    }
}
