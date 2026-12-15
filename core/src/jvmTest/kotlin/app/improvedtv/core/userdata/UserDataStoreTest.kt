package app.improvedtv.core.userdata

import app.improvedtv.core.catalog.CatalogKind.LIVE
import app.improvedtv.core.catalog.TestDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UserDataStoreTest {
    private var clock = 1_000L
    private val store = UserDataStore(TestDatabase().db) { clock }
    private val p = 1L
    private val q = 2L

    @Test
    fun favoritesNewestFirst() {
        store.setFavorite(p, LIVE, 1, true); clock += 1
        store.setFavorite(p, LIVE, 2, true)
        assertEquals(listOf(2L, 1L), store.favorites(p, LIVE))
    }

    @Test
    fun refavoritingKeepsOriginalDate() {
        store.setFavorite(p, LIVE, 1, true); clock += 1
        store.setFavorite(p, LIVE, 2, true); clock += 1
        store.setFavorite(p, LIVE, 1, true)
        assertEquals(listOf(2L, 1L), store.favorites(p, LIVE))
    }

    @Test
    fun unfavorite() {
        store.setFavorite(p, LIVE, 1, true)
        store.setFavorite(p, LIVE, 1, false)
        assertTrue(store.favorites(p, LIVE).isEmpty())
    }

    @Test
    fun progressOverwritten() {
        store.saveMovieProgress(p, 9, 1_000, 10_000)
        store.saveMovieProgress(p, 9, 5_000, 10_000)
        assertEquals(5_000, store.resumePoint(p, ResumeKind.MOVIE, 9)!!.positionMs)
    }

    @Test
    fun movieResumeRoundTrip() {
        store.saveMovieProgress(p, 21, 42_000, 100_000)
        val point = store.resumePoint(p, ResumeKind.MOVIE, 21)!!
        assertEquals(ResumePoint(ResumeKind.MOVIE, 21, 42_000, 100_000, clock, null), point)
        assertEquals(0.42f, point.fraction)
    }

    @Test
    fun finishedAtNinetyFivePercent() {
        store.saveMovieProgress(p, 1, 95_000, 100_000)
        assertTrue(store.resumePoint(p, ResumeKind.MOVIE, 1)!!.finished)
        assertTrue(store.continueWatching(p, ResumeKind.MOVIE).isEmpty())
    }

    @Test
    fun continueWatchingSkipsFinishedAndUnstarted() {
        store.saveMovieProgress(p, 1, 9_600, 10_000) // ≥ 95 % : terminé
        store.saveMovieProgress(p, 2, 0, 10_000)     // pas entamé
        store.saveMovieProgress(p, 3, 4_000, 10_000)
        assertEquals(listOf(3L), store.continueWatching(p, ResumeKind.MOVIE).map { it.itemId })
    }

    @Test
    fun continueWatchingMostRecentFirst() {
        store.saveMovieProgress(p, 1, 1_000, 10_000); clock += 10
        store.saveMovieProgress(p, 2, 1_000, 10_000)
        assertEquals(listOf(2L, 1L), store.continueWatching(p, ResumeKind.MOVIE).map { it.itemId })
    }

    private fun ep(series: Long, season: Int, number: Int) = EpisodeRef(series, season, number, "Épisode $number", "mkv")

    @Test
    fun continueWatchingEpisodesOnePerSeries() {
        clock = 10; store.saveEpisodeProgress(p, 701, ep(7, 1, 1), 1_000, 10_000)
        clock = 15; store.saveEpisodeProgress(p, 801, ep(8, 1, 1), 1_000, 10_000)
        clock = 20; store.saveEpisodeProgress(p, 702, ep(7, 1, 2), 1_000, 10_000)
        val resume = store.continueWatching(p, ResumeKind.EPISODE)
        assertEquals(listOf(702L, 801L), resume.map { it.itemId })
        assertEquals(ep(7, 1, 2), resume.first().episode)
        assertTrue(store.continueWatching(p, ResumeKind.MOVIE).isEmpty())
    }

    /** Relecture finale : s'arrêter entre deux épisodes est le cas courant ; la série reste dans « Reprendre ». */
    @Test
    fun finishedLastEpisodeKeepsTheSeries() {
        clock = 10; store.saveEpisodeProgress(p, 701, ep(7, 1, 1), 1_000, 10_000)
        clock = 20; store.saveEpisodeProgress(p, 702, ep(7, 1, 2), 10_000, 10_000)
        val resume = store.continueWatching(p, ResumeKind.EPISODE)
        assertEquals(listOf(702L), resume.map { it.itemId })
        assertTrue(resume.single().finished)
    }

    @Test
    fun episodeProgressBySeries() {
        store.saveEpisodeProgress(p, 701, ep(7, 1, 1), 1_000, 10_000)
        store.saveEpisodeProgress(p, 702, ep(7, 1, 2), 2_000, 10_000)
        store.saveEpisodeProgress(p, 801, ep(8, 1, 1), 3_000, 10_000)
        assertEquals(setOf(701L, 702L), store.episodeProgress(p, 7).keys)
        assertEquals(2_000, store.episodeProgress(p, 7).getValue(702).positionMs)
    }

    /** Lignes écrites avant la version 3 (sans colonnes d'épisode) : toujours lisibles. */
    @Test
    fun existingMovieRowsStillRead() {
        val t = TestDatabase()
        t.driver.execute(null, "INSERT INTO Progress(playlist_id, kind, item_id, position_ms, duration_ms, updated_at) VALUES (1, 'MOVIE', 21, 5000, 10000, 7)", 0)
        assertEquals(ResumePoint(ResumeKind.MOVIE, 21, 5_000, 10_000, 7, null), UserDataStore(t.db) { 0 }.resumePoint(1, ResumeKind.MOVIE, 21))
    }

    @Test
    fun playlistsIsolated() {
        store.setFavorite(p, LIVE, 1, true)
        store.saveMovieProgress(p, 3, 4_000, 10_000)
        assertTrue(store.favorites(q, LIVE).isEmpty())
        store.deletePlaylistData(p)
        assertTrue(store.favorites(p, LIVE).isEmpty())
        assertTrue(store.continueWatching(p, ResumeKind.MOVIE).isEmpty())
    }
}
