package app.improvedtv.core.epg

import app.improvedtv.core.catalog.TestDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpgStoreTest {
    private val t = TestDatabase()
    private val store = EpgStore(t.db)
    private val p = 1L
    private val q = 2L
    private val h = 3_600L
    private val t0 = 1_797_188_400L // 13/12/2026 20:00 heure de Paris

    private fun prog(title: String, start: Long, stop: Long, channel: String = "tf1.fr") =
        ProgrammeRow(channel, start, stop, title, null, null, null)

    private val evening = listOf(prog("19h", t0 - h, t0), prog("20h", t0, t0 + h), prog("21h", t0 + h, t0 + 2 * h))

    private fun commit(rows: List<ProgrammeRow>, playlist: Long = p): Long {
        val g = store.beginGeneration(playlist)
        store.insertProgrammes(playlist, g, rows)
        store.commitGeneration(playlist, g, 1_000, rows.size)
        return g
    }

    private fun titles(playlist: Long = p) = store.programmes(playlist, "tf1.fr", t0 - 10 * h, t0 + 10 * h).map { it.title }

    @Test
    fun readersSeeOldGenerationUntilCommit() {
        commit(evening)
        val g2 = store.beginGeneration(p)
        store.insertProgrammes(p, g2, listOf(prog("nouveau", t0, t0 + h)))
        assertEquals(listOf("19h", "20h", "21h"), titles())
        store.commitGeneration(p, g2, 2_000, 1)
        assertEquals(listOf("nouveau"), titles())
        assertEquals(1, store.state(p)!!.programmeCount)
    }

    @Test
    fun discardAndLeftoversKeepPreviousGuide() {
        val g1 = commit(evening)
        val g2 = store.beginGeneration(p)
        store.insertProgrammes(p, g2, listOf(prog("x", t0, t0 + h))) // app tuée ici
        assertEquals(g2, store.beginGeneration(p))
        assertEquals(0, t.count("SELECT COUNT(*) FROM Programme WHERE generation = $g2"))
        store.insertProgrammes(p, g2, listOf(prog("y", t0, t0 + h)))
        store.discardGeneration(p, g2)
        assertEquals(listOf("19h", "20h", "21h"), titles())
        assertEquals(g1, store.state(p)!!.generation)
    }

    @Test
    fun pruneRemovesOldGenerations() {
        val g1 = commit(evening)
        commit(listOf(prog("seul", t0, t0 + h)))
        store.pruneOldGenerations(p)
        assertEquals(0, t.count("SELECT COUNT(*) FROM Programme WHERE generation = $g1"))
    }

    @Test
    fun nowAndNext() {
        commit(evening)
        val nn = store.nowNext(p, listOf("tf1.fr"), t0 + 30 * 60).getValue("tf1.fr")
        assertEquals("20h", nn.now!!.title)
        assertEquals("21h", nn.next!!.title)
    }

    @Test
    fun gapGivesNoCurrentButNext() {
        commit(listOf(prog("A", t0, t0 + h), prog("B", t0 + 2 * h, t0 + 3 * h)))
        val nn = store.nowNext(p, listOf("tf1.fr"), t0 + h + 600).getValue("tf1.fr")
        assertNull(nn.now)
        assertEquals("B", nn.next!!.title)
    }

    @Test
    fun unknownChannelGivesEmptyEntry() {
        commit(evening)
        assertEquals(NowNext(null, null), store.nowNext(p, listOf("inconnue"), t0).getValue("inconnue"))
    }

    @Test
    fun idsAreNormalized() {
        commit(listOf(prog("20h", t0, t0 + h, channel = " TF1.fr ")))
        assertNotNull(store.nowNext(p, listOf(" TF1.FR"), t0 + 60)[EpgIds.normalize(" TF1.FR")]!!.now)
    }

    @Test
    fun manyIdsDoNotHitVariableLimit() {
        commit(evening)
        val result = store.nowNext(p, (1..1_500).map { "c$it" } + "tf1.fr", t0 + 60)
        assertEquals("20h", result.getValue("tf1.fr").now!!.title)
    }

    @Test
    fun rangeReturnsOverlappingProgrammesInOrder() {
        commit(evening.reversed())
        assertEquals(listOf("20h", "21h"), store.programmes(p, "tf1.fr", t0 + 30 * 60, t0 + h + 30 * 60).map { it.title })
    }

    @Test
    fun playlistsIsolatedAndDeletable() {
        commit(evening, playlist = p)
        commit(listOf(prog("Q", t0, t0 + h)), playlist = q)
        store.deletePlaylistData(p)
        assertTrue(titles(p).isEmpty())
        assertNull(store.state(p))
        assertEquals(listOf("Q"), titles(q))
    }
}
