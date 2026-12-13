package app.improvedtv.core.userdata

import app.improvedtv.core.catalog.CatalogKind.LIVE
import app.improvedtv.core.catalog.CatalogKind.MOVIE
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
        store.saveProgress(p, MOVIE, 9, 1_000, 10_000)
        store.saveProgress(p, MOVIE, 9, 5_000, 10_000)
        assertEquals(5_000, store.progress(p, MOVIE, 9)!!.positionMs)
    }

    @Test
    fun continueWatchingSkipsFinishedAndUnstarted() {
        store.saveProgress(p, MOVIE, 1, 9_600, 10_000) // ≥ 95 % : terminé
        store.saveProgress(p, MOVIE, 2, 0, 10_000)     // pas entamé
        store.saveProgress(p, MOVIE, 3, 4_000, 10_000)
        assertEquals(listOf(3L), store.continueWatching(p).map { it.itemId })
    }

    @Test
    fun continueWatchingMostRecentFirst() {
        store.saveProgress(p, MOVIE, 1, 1_000, 10_000); clock += 10
        store.saveProgress(p, MOVIE, 2, 1_000, 10_000)
        assertEquals(listOf(2L, 1L), store.continueWatching(p).map { it.itemId })
    }

    @Test
    fun playlistsIsolated() {
        store.setFavorite(p, LIVE, 1, true)
        store.saveProgress(p, MOVIE, 3, 4_000, 10_000)
        assertTrue(store.favorites(q, LIVE).isEmpty())
        store.deletePlaylistData(p)
        assertTrue(store.favorites(p, LIVE).isEmpty())
        assertTrue(store.continueWatching(p).isEmpty())
    }
}
