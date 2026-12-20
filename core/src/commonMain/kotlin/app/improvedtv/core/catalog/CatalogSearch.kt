package app.improvedtv.core.catalog

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.text.TextNormalizer

data class SearchHit(val kind: CatalogKind, val itemId: Long, val name: String, val categoryId: String?)

/** Résultats regroupés par sorte (écran de recherche : chaînes, films, séries). */
data class GroupedSearch(val channels: List<SearchHit>, val movies: List<SearchHit>, val series: List<SearchHit>) {
    val isEmpty: Boolean get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()
}

/**
 * Recherche indexée (FTS4) sur les noms normalisés : sans accents, chaque mot en préfixe (« tf1 fh » → « tf1* fh* »).
 * Génération courante uniquement, et seulement dans les catégories montrées (langue gardée ou décision « montrer ») :
 * les catégories cachées ou « à trier » n'apparaissent pas.
 */
class CatalogSearch(private val db: ImprovedTVDatabase, private val settings: LanguageSettings) {

    fun search(playlistId: Long, query: String, kinds: Set<CatalogKind>, limit: Int = 50): List<SearchHit> {
        // La requête FTS n'est construite qu'à partir de mots normalisés (lettres et chiffres en minuscules) :
        // aucune syntaxe FTS (guillemets, opérateurs en majuscules, *, -) ne peut y passer.
        // FTS4 refuse les expressions trop profondes (« maximum depth 12 ») : on garde les premiers mots.
        val tokens = TextNormalizer.tokens(query).take(MAX_TERMS)
        if (tokens.isEmpty() || kinds.isEmpty()) return emptyList()
        val match = tokens.joinToString(" ") { "$it*" }
        return db.catalogQueries
            .search(match, playlistId, kinds.map { it.name }, settings.keptLanguages(), if (settings.noLanguageShown()) 1L else 0L, limit.toLong())
            .executeAsList()
            .map { SearchHit(CatalogKind.valueOf(it.kind), it.item_id, it.name, it.category_id) }
    }

    /** Une recherche par sorte, chacune limitée à [perKind] : une sorte très fournie ne masque pas les autres. */
    fun searchGrouped(playlistId: Long, query: String, perKind: Int = 30): GroupedSearch = GroupedSearch(
        channels = search(playlistId, query, setOf(CatalogKind.LIVE), perKind),
        movies = search(playlistId, query, setOf(CatalogKind.MOVIE), perKind),
        series = search(playlistId, query, setOf(CatalogKind.SERIES), perKind),
    )

    /**
     * Pourquoi une recherche ne trouve rien : taille de l'index, correspondances avant le filtre des langues, titres de
     * la playlist, langues gardées. Affiché sous « Aucun résultat » (diagnostic sur l'appareil).
     */
    fun diagnostics(playlistId: Long, query: String): String {
        val tokens = TextNormalizer.tokens(query).take(MAX_TERMS)
        val matches = if (tokens.isEmpty()) 0L else db.catalogQueries.countSearchMatches(tokens.joinToString(" ") { "$it*" }).executeAsOne()
        val index = db.catalogQueries.countSearchIndex().executeAsOne()
        val items = db.catalogQueries.countCurrentItems(playlistId).executeAsOne()
        val kept = settings.keptLanguages().sorted().joinToString(", ").ifEmpty { "aucune" }
        return "Index : $index entrées · $items titres · $matches correspondances avant filtre · langues : $kept"
    }

    private companion object {
        const val MAX_TERMS = 8
    }
}
