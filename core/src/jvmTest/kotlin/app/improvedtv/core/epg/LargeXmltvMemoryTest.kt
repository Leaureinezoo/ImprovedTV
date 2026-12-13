package app.improvedtv.core.epg

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Un guide de ~100 Mo lu depuis un fichier, sous un tas de test limité à 320 Mo : rien n'est gardé en mémoire. */
class LargeXmltvMemoryTest {
    @Test
    fun largeGuideStreamsWithinMemory() {
        val path = Path(SystemTemporaryDirectory, "xmltv-test-${Random.nextLong()}.xml")
        val programmes = 500_000
        try {
            SystemFileSystem.sink(path).buffered().use { sink ->
                sink.writeString("""<?xml version="1.0" encoding="UTF-8"?><tv>""")
                for (i in 0 until programmes) {
                    sink.writeString(
                        """<programme start="20261213200000 +0100" stop="20261213210000 +0100" channel="chaine${i % 2000}.fr">""" +
                            """<title lang="fr">Programme numéro $i</title><desc lang="fr">Une description assez longue pour ressembler """ +
                            """à un vrai guide, épisode $i, avec des accents et des &amp; entités.</desc></programme>""",
                    )
                }
                sink.writeString("</tv>")
            }
            var count = 0
            SystemFileSystem.source(path).buffered().use { source -> XmltvParser().parse(source) { count++ } }
            assertEquals(programmes, count)
        } finally {
            SystemFileSystem.delete(path, mustExist = false)
        }
    }
}
