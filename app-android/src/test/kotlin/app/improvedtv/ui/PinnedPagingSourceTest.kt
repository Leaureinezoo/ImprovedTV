package app.improvedtv.ui

import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.testing.TestPager
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.feature.live.ChannelRow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PinnedPagingSourceTest {
    private fun row(id: Long) = ChannelRow(ItemRow(id, "C$id", "c", null, null, false, null, null, null, id.toInt()), DisplayName("C$id", null), null, false)

    private var current: Long? = 1L
    private var total = 120
    private var idOf: (Int) -> Long = { it.toLong() }
    private val fetched = mutableListOf<Triple<Long, Int, Int>>()
    private fun source() = PinnedPagingSource<ChannelRow>(currentGeneration = { current }, idOf = { it.item.id }) { generation, offset, limit ->
        fetched += Triple(generation, offset, limit)
        (offset until minOf(offset + limit, total)).map { row(idOf(it)) }
    }

    private val config = PagingConfig(pageSize = 50, initialLoadSize = 50, enablePlaceholders = false)

    @Test
    fun loadsConsecutivePagesWithoutOverlap() = runTest {
        val pager = TestPager(config, source())
        pager.refresh()
        pager.append()
        val last = pager.append() as PagingSource.LoadResult.Page
        assertEquals((0L until 120L).toList(), pager.getPages().flatMap { it.data }.map { it.item.id })
        assertEquals(null, last.nextKey)
    }

    @Test
    fun prependNeverOverlaps() = runTest {
        val pager = TestPager(config, source())
        pager.refresh(initialKey = 30)
        pager.prepend()
        assertEquals((0L until 80L).toList(), pager.getPages().flatMap { it.data }.map { it.item.id })
    }

    /** Un rechargement a remplacé la génération : la liste doit être rechargée, pas complétée avec l'ancienne. */
    @Test
    fun invalidAfterGenerationChange() = runTest {
        val pager = TestPager(config, source())
        pager.refresh()
        current = 2L
        assertIs<PagingSource.LoadResult.Invalid<Int, ChannelRow>>(pager.append())
        assertEquals(listOf(1L), fetched.map { it.first }.distinct())
    }

    /** Revue finale I1 : une source créée juste avant la bascule lit la nouvelle génération, sans boucle d'invalidations. */
    @Test
    fun generationIsPinnedAtFirstLoad() = runTest {
        val source = source()
        current = 2L
        val pager = TestPager(config, source)
        assertIs<PagingSource.LoadResult.Page<Int, ChannelRow>>(pager.refresh())
        assertEquals(listOf(2L), fetched.map { it.first }.distinct())
    }

    /** Revue finale I1 : après une invalidation (favori, guide, bascule), la liste repart de la page affichée, pas du haut. */
    @Test
    fun refreshKeyIsTheVisiblePageAfterAnEarlierRefresh() = runTest {
        total = 2_000
        val source = source()
        val pager = TestPager(config, source)
        pager.refresh(initialKey = 250) // déjà rechargée une fois autour de la ligne 250
        pager.append()                  // lignes 300 à 349
        val state = pager.getPagingState(anchorPosition = 60) // 60e ligne chargée = ligne 310
        assertEquals(300, source.getRefreshKey(state))
    }

    /** Revue finale I1 : une même chaîne deux fois dans la catégorie n'apparaît qu'une fois (clé de ligne = id de la chaîne). */
    @Test
    fun duplicateChannelShownOnce() = runTest {
        idOf = { if (it == 70) 10L else it.toLong() }
        val pager = TestPager(config, source())
        pager.refresh()
        pager.append()
        val ids = pager.getPages().flatMap { it.data }.map { it.item.id }
        assertEquals(ids.distinct(), ids)
        assertEquals(99, ids.size)
    }
}
