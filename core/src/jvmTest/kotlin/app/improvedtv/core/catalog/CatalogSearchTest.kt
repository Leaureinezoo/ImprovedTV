package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageDetector
import app.improvedtv.core.language.LanguageSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CatalogSearchTest {
    private val t = TestDatabase()
    private val store = CatalogStore(t.db)
    private val settings = LanguageSettings(t.db)
    private val catalogSearch = CatalogSearch(t.db, settings)
    private val p = 1L
    private val q = 2L

    private fun fill(playlist: Long, kind: CatalogKind, categories: List<Pair<String, String>>, items: List<Triple<Long, String, String>>) {
        val g = store.beginGeneration(playlist, kind)
        store.insertCategories(playlist, kind, g, categories.mapIndexed { i, (id, name) -> CategoryRow(id, name, i, LanguageDetector.detect(name, settings.rules())) })
        store.insertItems(playlist, kind, g, items.mapIndexed { i, (id, name, cat) -> item(id, cat, i, name) })
        store.commitGeneration(playlist, kind, g, 1, items.size)
    }

    init {
        val cats = listOf("fr-gen" to "FR | Généraliste", "de-sport" to "DE | Sport", "4k" to "4K UHD")
        fill(p, CatalogKind.LIVE, cats, listOf(
            Triple(1L, "FR| TF1 FHD", "fr-gen"),
            Triple(2L, "FR| Sport Infos", "fr-gen"),
            Triple(3L, "DE| Sport 1", "de-sport"),
            Triple(4L, "UHD Sport", "4k"),
        ))
        fill(p, CatalogKind.MOVIE, cats, listOf(Triple(10L, "Les Misérables", "fr-gen")))
        fill(q, CatalogKind.LIVE, listOf("x" to "FR | Autre"), listOf(Triple(1L, "Canal Q", "x")))
    }

    private fun search(text: String, playlist: Long = p) = catalogSearch.search(playlist, text, CatalogKind.entries.toSet())

    @Test fun accentInsensitivePrefix() = assertEquals(listOf("Les Misérables"), search("miser").map { it.name })
    @Test fun multiTokenPrefix() = assertEquals(listOf("FR| TF1 FHD"), search("tf1 fh").map { it.name })
    @Test fun hiddenAndUnsortedExcluded() = assertEquals(listOf("FR| Sport Infos"), search("sport").map { it.name })
    @Test fun userDecisionShowsCategoryInSearch() {
        store.setDecision(p, CatalogKind.LIVE, "4k", true)
        assertTrue("UHD Sport" in search("sport").map { it.name })
    }
    @Test fun otherPlaylistExcluded() = assertTrue(search("tf1", playlist = q).isEmpty())
    @Test fun specialCharactersNeverThrow() {
        for (text in listOf("\"", "*", "-", "a:b", "🇫🇷", "NEAR", "tf1 OR", "(", "AND NOT")) search(text)
    }
    @Test fun blankQueryEmpty() = assertTrue(search("   ").isEmpty())
    @Test fun kindReported() = assertEquals(CatalogKind.MOVIE, search("miserables").single().kind)

    /** Revue finale : un texte collé très long (des milliers de mots) ne doit pas dépasser les limites de FTS. */
    @Test fun hugeQueryDoesNotThrow() { search((1..5_000).joinToString(" ") { "mot$it" }) }

    /** Phase 1c-2 : un film rangé dans deux catégories montrées n'apparaît qu'une fois. */
    @Test fun sameItemInTwoShownCategoriesOnce() {
        val r = 3L
        fill(r, CatalogKind.MOVIE, listOf("fr-films" to "FR | Films", "fr-action" to "FR | Action"),
            listOf(Triple(21L, "Intouchables", "fr-films"), Triple(21L, "Intouchables", "fr-action")))
        val hits = catalogSearch.search(r, "intouch", setOf(CatalogKind.MOVIE))
        assertEquals(listOf(21L), hits.map { it.itemId })
        assertEquals("fr-films", hits.single().categoryId) // catégorie montrée la plus haute
    }

    @Test fun groupedByKindWithLimitPerKind() {
        val r = 4L
        val fr = listOf("fr" to "FR | Tout")
        fill(r, CatalogKind.LIVE, fr, listOf(Triple(1L, "FR| Lupin TV", "fr")))
        fill(r, CatalogKind.MOVIE, fr, (100L until 140L).map { Triple(it, "Lupin film $it", "fr") })
        fill(r, CatalogKind.SERIES, fr, listOf(Triple(30L, "Lupin", "fr")))
        val g = catalogSearch.searchGrouped(r, "lupin")
        assertEquals(listOf(1L), g.channels.map { it.itemId })
        assertEquals(30, g.movies.size)
        assertEquals(listOf(30L), g.series.map { it.itemId })
        assertTrue(g.movies.all { it.kind == CatalogKind.MOVIE })
    }

    @Test fun emptyQueryGivesEmptyGroups() = assertTrue(catalogSearch.searchGrouped(p, "  ").isEmpty)

    /** Review Focus 5 : recherche et guide suivent le réglage « Catégories sans langue » (cachées par défaut). */
    @Test
    fun searchAndGuideFollowNoLanguageSetting() {
        assertTrue(search("uhd").isEmpty(), "catégorie sans langue cachée par défaut")
        settings.setNoLanguageShown(true)
        assertEquals(listOf("UHD Sport"), search("uhd").map { it.name })
        // Guide : seules les chaînes montrées gardent leurs programmes.
        val r = 3L
        val g = store.beginGeneration(r, CatalogKind.LIVE)
        store.insertCategories(r, CatalogKind.LIVE, g, listOf(CategoryRow("fr", "FR | Infos", 0, "fr"), CategoryRow("ev", "Événements", 1, null)))
        store.insertItems(r, CatalogKind.LIVE, g, listOf(
            item(1, "fr").copy(epgChannelId = "tf1.fr"),
            item(2, "ev").copy(epgChannelId = "match.ev"),
        ))
        store.commitGeneration(r, CatalogKind.LIVE, g, 1, 2)
        fun guideChannels() = t.db.catalogQueries.shownEpgChannelIds(r, settings.keptLanguages(), if (settings.noLanguageShown()) 1L else 0L).executeAsList().toSet()
        assertEquals(setOf("tf1.fr", "match.ev"), guideChannels())
        settings.setNoLanguageShown(false)
        assertEquals(setOf("tf1.fr"), guideChannels())
    }
}
