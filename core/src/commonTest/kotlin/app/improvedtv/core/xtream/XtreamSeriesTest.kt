package app.improvedtv.core.xtream

import app.improvedtv.core.model.Episode
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class XtreamSeriesTest {
    @Test
    fun seriesListTolerant() = runTest {
        val s = clientReturning(SERIES_LIST).seriesFlow().toList()
        assertEquals(listOf(7L, 8L), s.map { it.seriesId })
        assertNull(s[0].tmdbId)
        assertEquals(1399L, s[1].tmdbId)
    }

    @Test
    fun seriesInfoEpisodesKeyedBySeason() = runTest {
        val info = clientReturning(SERIES_INFO_OBJECT).seriesInfo(7)
        assertEquals(listOf(1, 2), info.seasons)
        assertEquals(Episode(1001, 1, 1, "Pilote", "mkv"), info.episodes.first())
        assertEquals(listOf(1001L, 1002L, 2001L), info.episodes.map { it.id })
    }

    @Test
    fun seriesInfoEpisodesAsArray() = runTest {
        assertEquals(listOf(1, 2), clientReturning(SERIES_INFO_ARRAY).seriesInfo(7).seasons)
    }
}
