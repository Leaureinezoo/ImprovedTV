package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageSettings
import kotlin.test.Test
import kotlin.test.assertEquals

/** Diagnostic de la recherche : index, correspondances avant filtre, titres, langues. */
class CatalogSearchDiagnosticsTest {
    @Test
    fun countsIndexMatchesAndItems() {
        val t = TestDatabase()
        val settings = LanguageSettings(t.db)
        settings.setAllKept(false)
        settings.setKeptLanguages(setOf("fr"))
        val store = CatalogStore(t.db)
        val g = store.beginGeneration(1, CatalogKind.SERIES)
        store.insertCategories(1, CatalogKind.SERIES, g, listOf(CategoryRow("1", "DE | Serien", 0, "de")))
        store.insertItems(1, CatalogKind.SERIES, g, listOf(ItemRow(5, "DE - Dexter", "1", null, null, false, null, null, null, 1)))
        store.commitGeneration(1, CatalogKind.SERIES, g, 1, 1)
        val search = CatalogSearch(t.db, settings)
        assertEquals(emptyList(), search.search(1, "dexter", setOf(CatalogKind.SERIES)))
        assertEquals("Index : 1 entrées · 1 titres · 1 correspondances avant filtre · langues : fr", search.diagnostics(1, "dexter"))
    }
}
