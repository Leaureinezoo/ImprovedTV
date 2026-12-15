package app.improvedtv.core.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogStoreTest {
    private val t = TestDatabase()
    private val store = CatalogStore(t.db)
    private val p = 1L
    private val q = 2L
    private val live = CatalogKind.LIVE

    private fun commit(
        rows: List<ItemRow>,
        playlist: Long = p,
        kind: CatalogKind = live,
        categories: List<CategoryRow> = listOf(CategoryRow("c", "FR | Infos", 0, "fr")),
        syncedAt: Long = 1_000,
    ): Long {
        val g = store.beginGeneration(playlist, kind)
        store.insertCategories(playlist, kind, g, categories)
        store.insertItems(playlist, kind, g, rows)
        store.commitGeneration(playlist, kind, g, syncedAt, rows.size)
        return g
    }

    @Test
    fun readersSeeOldGenerationUntilCommit() {
        commit(items(3))
        val g2 = store.beginGeneration(p, live)
        store.insertCategories(p, live, g2, listOf(CategoryRow("c", "FR | Infos", 0, "fr")))
        store.insertItems(p, live, g2, items(5))
        assertEquals(3, store.items(p, live, "c", 0, 100).size)
        store.commitGeneration(p, live, g2, 2_000, 5)
        assertEquals(5, store.items(p, live, "c", 0, 100).size)
        assertEquals(5, store.state(p, live)!!.itemCount)
    }

    @Test
    fun discardKeepsPreviousContent() {
        val g1 = commit(items(3))
        val g2 = store.beginGeneration(p, live)
        store.insertItems(p, live, g2, items(5))
        store.discardGeneration(p, live, g2)
        assertEquals(3, store.items(p, live, "c", 0, 100).size)
        assertEquals(g1, store.state(p, live)!!.generation)
        assertEquals(0, t.count("SELECT COUNT(*) FROM CatalogItem WHERE generation = $g2"))
    }

    @Test
    fun beginGenerationClearsLeftovers() {
        commit(items(3))
        val g2 = store.beginGeneration(p, live)
        store.insertItems(p, live, g2, items(5)) // l'app est tuée ici : ni commit ni discard
        assertEquals(g2, store.beginGeneration(p, live))
        assertEquals(0, t.count("SELECT COUNT(*) FROM CatalogItem WHERE generation = $g2"))
        assertEquals(3, t.count("SELECT COUNT(*) FROM CatalogSearch"))
    }

    @Test
    fun pruneRemovesOldRowsAndSearchEntries() {
        val g1 = commit(items(3))
        commit(items(4))
        store.pruneOldGenerations(p, live)
        assertEquals(0, t.count("SELECT COUNT(*) FROM CatalogItem WHERE generation = $g1"))
        assertEquals(0, t.count("SELECT COUNT(*) FROM Category WHERE generation = $g1"))
        assertEquals(4, t.count("SELECT COUNT(*) FROM CatalogSearch"))
    }

    @Test
    fun itemsArePagedInPositionOrder() {
        commit(items(20).reversed(), kind = CatalogKind.MOVIE)
        assertEquals(listOf(10L, 11L), store.items(p, CatalogKind.MOVIE, "c", offset = 10, limit = 2).map { it.id })
    }

    @Test
    fun duplicateStreamInTwoCategoriesKept() {
        commit(
            listOf(item(5, "a", 0), item(5, "b", 0)),
            categories = listOf(CategoryRow("a", "A", 0, "fr"), CategoryRow("b", "B", 1, "fr")),
        )
        assertEquals(listOf(5L), store.items(p, live, "a", 0, 10).map { it.id })
        assertEquals(listOf(5L), store.items(p, live, "b", 0, 10).map { it.id })
    }

    @Test
    fun decisionsSurviveRefresh() {
        commit(items(1))
        store.setDecision(p, live, "c", false)
        commit(items(2))
        assertEquals(false, store.categories(p, live).single { it.id == "c" }.userDecision)
        store.setDecision(p, live, "c", null)
        assertNull(store.categories(p, live).single { it.id == "c" }.userDecision)
    }

    @Test
    fun categoriesInPositionOrderWithLanguage() {
        commit(items(1), categories = listOf(CategoryRow("z", "DE | Sport", 1, "de"), CategoryRow("c", "FR | Infos", 0, "fr")))
        assertEquals(listOf("FR | Infos" to "fr", "DE | Sport" to "de"), store.categories(p, live).map { it.name to it.language })
    }

    @Test
    fun updateCategoryLanguagesRewritesCurrentGeneration() {
        commit(items(1), categories = listOf(CategoryRow("c", "4K UHD", 0, null)))
        store.updateCategoryLanguages(p, live) { name -> if (name == "4K UHD") "fr" else null }
        assertEquals("fr", store.categories(p, live).single().language)
    }

    @Test
    fun playlistsAreIsolatedAndDeletable() {
        commit(items(3), playlist = p)
        commit(items(2), playlist = q)
        store.setDecision(p, live, "c", true)
        store.deletePlaylistData(p)
        assertTrue(store.items(p, live, "c", 0, 10).isEmpty())
        assertNull(store.state(p, live))
        assertEquals(2, store.items(q, live, "c", 0, 10).size)
        assertEquals(0, t.count("SELECT COUNT(*) FROM CategoryDecision WHERE playlist_id = $p"))
        assertEquals(2, t.count("SELECT COUNT(*) FROM CatalogSearch"))
        assertFalse(store.categories(q, live).isEmpty())
    }

    /** Phase 1c : une liste paginée lit toutes ses pages dans la même génération, même si un rechargement bascule entre deux pages. */
    @Test
    fun pagesKeepTheirGenerationDuringRefresh() {
        val g1 = commit(items(100))
        val page1 = store.items(p, live, "c", 0, 50, generation = g1)
        commit((1000L until 1100L).map { item(it, position = (it - 1000).toInt()) }) // génération 2, autres chaînes
        val page2 = store.items(p, live, "c", 50, 50, generation = g1)
        assertEquals((0L until 100L).toList(), (page1 + page2).map { it.id })
    }

    @Test
    fun itemsByIdsKeepsRequestedOrder() {
        commit(items(1200))
        val ids = listOf(7L, 3L, 1100L, 42L) + (500L until 1000L) // plus de 500 ids : lecture par paquets
        assertEquals(ids, store.itemsByIds(p, live, ids).map { it.id })
        assertEquals(listOf(3L), store.itemsByIds(p, live, listOf(99_999L, 3L)).map { it.id }) // id disparu ignoré
    }

    /** Phase 1c-2, « Ajoutés récemment » : plus récents d'abord, catégories montrées seulement. */
    @Test
    fun recentlyAddedNewestFirstInShownCategoriesOnly() {
        val movie = CatalogKind.MOVIE
        val g = commit(
            listOf(
                item(1, "fr").copy(addedAtEpochSeconds = 10), item(2, "fr").copy(addedAtEpochSeconds = 30),
                item(3, "fr").copy(addedAtEpochSeconds = 20), item(4, "de").copy(addedAtEpochSeconds = 40),
            ),
            kind = movie,
            categories = listOf(CategoryRow("fr", "FR | Films", 0, "fr"), CategoryRow("de", "DE | Filme", 1, "de")),
        )
        assertEquals(listOf(2L, 3L, 1L), store.recentlyAdded(p, movie, setOf("fr", "en"), 0, 10, g).map { it.id })
    }

    @Test
    fun recentlyAddedWithoutDateComesLast() {
        val movie = CatalogKind.MOVIE
        val g = commit(
            listOf(item(1, "fr"), item(2, "fr").copy(addedAtEpochSeconds = 5), item(3, "fr").copy(addedAtEpochSeconds = 0)),
            kind = movie,
            categories = listOf(CategoryRow("fr", "FR | Films", 0, "fr")),
        )
        assertEquals(2L, store.recentlyAdded(p, movie, setOf("fr"), 0, 10, g).first().id)
    }
}
