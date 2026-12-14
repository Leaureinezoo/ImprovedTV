package app.improvedtv.feature.live

import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.testing.TestPager
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.core.catalog.ItemRow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ChannelPagingSourceTest {
    private fun row(id: Long) = ChannelRow(ItemRow(id, "C$id", "c", null, null, false, null, null, null, id.toInt()), DisplayName("C$id", null), null, false)

    private var current = 1L
    private val fetched = mutableListOf<Triple<Long, Int, Int>>()
    private fun source() = ChannelPagingSource(pinnedGeneration = 1L, currentGeneration = { current }) { generation, offset, limit ->
        fetched += Triple(generation, offset, limit)
        (offset until minOf(offset + limit, 120)).map { row(it.toLong()) }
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
}
