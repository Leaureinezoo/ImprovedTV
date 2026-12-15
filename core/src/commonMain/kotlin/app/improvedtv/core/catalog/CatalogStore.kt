package app.improvedtv.core.catalog

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.text.TextNormalizer

enum class CatalogKind { LIVE, MOVIE, SERIES }

data class CategoryRow(val id: String, val name: String, val position: Int, val language: String?)

data class ItemRow(
    val id: Long,
    val name: String,
    val categoryId: String?,
    val imageUrl: String?,
    val epgChannelId: String?,
    val hasArchive: Boolean,
    val archiveDays: Int?,
    val containerExtension: String?,
    val tmdbId: Long?,
    val position: Int,
    /** Date d'ajout chez le fournisseur (films, séries), pour « Ajoutés récemment ». */
    val addedAtEpochSeconds: Long? = null,
)

/** Catégorie de la génération courante, avec sa langue détectée et la décision éventuelle de l'utilisateur. */
data class CategoryView(val id: String, val name: String, val language: String?, val userDecision: Boolean?)

data class CatalogStateView(val generation: Long, val syncedAtEpochSeconds: Long?, val itemCount: Int)

/**
 * Catalogue SQLite par playlist et par sorte, écrit par générations : un rechargement remplit une nouvelle
 * génération pendant que l'ancienne reste lisible, puis `commitGeneration` bascule en une écriture.
 * Un rechargement qui échoue (ou une app tuée en plein milieu) ne laisse qu'une génération orpheline,
 * effacée par `discardGeneration` ou par le `beginGeneration` suivant.
 */
class CatalogStore(private val db: ImprovedTVDatabase) {
    private val q = db.catalogQueries

    /** Prépare la génération suivante et efface ses restes éventuels (rechargement interrompu). */
    fun beginGeneration(playlistId: Long, kind: CatalogKind): Long {
        val next = (state(playlistId, kind)?.generation ?: 0L) + 1
        clearGeneration(playlistId, kind, next)
        return next
    }

    fun insertCategories(playlistId: Long, kind: CatalogKind, generation: Long, rows: List<CategoryRow>) = db.transaction {
        for (row in rows) {
            q.insertCategory(playlistId, kind.name, generation, row.id, row.name, row.position.toLong(), row.language)
        }
    }

    /** Insère un lot d'éléments et leur entrée dans l'index de recherche, en une transaction. */
    fun insertItems(playlistId: Long, kind: CatalogKind, generation: Long, rows: List<ItemRow>) = db.transaction {
        for (row in rows) {
            q.insertItem(
                playlistId, kind.name, generation, row.id, row.name, row.categoryId, row.imageUrl, row.epgChannelId,
                if (row.hasArchive) 1L else 0L, row.archiveDays?.toLong(), row.containerExtension, row.tmdbId,
                row.position.toLong(), row.addedAtEpochSeconds,
            )
            val rowId = q.lastInsertRowId().executeAsOne()
            q.insertSearch(TextNormalizer.normalize(row.name), rowId)
        }
    }

    fun commitGeneration(playlistId: Long, kind: CatalogKind, generation: Long, syncedAtEpochSeconds: Long, itemCount: Int) =
        q.upsertState(playlistId, kind.name, generation, syncedAtEpochSeconds, itemCount.toLong())

    fun discardGeneration(playlistId: Long, kind: CatalogKind, generation: Long) = clearGeneration(playlistId, kind, generation)

    /**
     * Efface les générations antérieures à la courante, par lots : les lecteurs ne voient jamais que la génération
     * courante, on peut donc supprimer en plusieurs petites transactions sans rien exposer d'incohérent.
     */
    fun pruneOldGenerations(playlistId: Long, kind: CatalogKind) {
        val current = state(playlistId, kind)?.generation ?: return
        deleteItemsInBatches { limit -> q.rowIdsOlderThan(playlistId, kind.name, current, limit).executeAsList() }
        q.deleteCategoriesOlderThan(playlistId, kind.name, current)
    }

    fun state(playlistId: Long, kind: CatalogKind): CatalogStateView? =
        q.stateFor(playlistId, kind.name).executeAsOneOrNull()?.let {
            CatalogStateView(it.current_generation, it.synced_at, it.item_count.toInt())
        }

    fun categories(playlistId: Long, kind: CatalogKind): List<CategoryView> {
        val generation = state(playlistId, kind)?.generation ?: return emptyList()
        return q.categoriesFor(playlistId, kind.name, generation).executeAsList().map {
            CategoryView(it.category_id, it.name, it.language, it.visible?.let { visible -> visible == 1L })
        }
    }

    fun items(playlistId: Long, kind: CatalogKind, categoryId: String, offset: Long, limit: Long): List<ItemRow> {
        val generation = state(playlistId, kind)?.generation ?: return emptyList()
        return items(playlistId, kind, categoryId, offset, limit, generation)
    }

    /**
     * Page d'une catégorie dans une génération imposée : une liste paginée lit toutes ses pages dans la même génération.
     * Une fois cette génération remplacée puis nettoyée, la lecture est vide : la liste doit alors être rechargée.
     */
    fun items(playlistId: Long, kind: CatalogKind, categoryId: String, offset: Long, limit: Long, generation: Long): List<ItemRow> =
        q.itemsByCategory(playlistId, kind.name, generation, categoryId, limit, offset, ::itemRow).executeAsList()

    /**
     * « Ajoutés récemment » : catégories montrées seulement (choix manuels, langues, réglage « sans langue »), plus
     * récents d'abord, dans une génération imposée (pagination).
     */
    fun recentlyAdded(
        playlistId: Long, kind: CatalogKind, keptLanguages: Set<String>, offset: Long, limit: Long, generation: Long,
        noLanguageShown: Boolean = false,
    ): List<ItemRow> =
        q.recentlyAdded(playlistId, kind.name, generation, keptLanguages, if (noLanguageShown) 1L else 0L, limit, offset, ::itemRow).executeAsList()

    /** Éléments de [ids] dans la génération courante, dans l'ordre de [ids] ; les ids disparus sont ignorés. */
    fun itemsByIds(playlistId: Long, kind: CatalogKind, ids: List<Long>): List<ItemRow> {
        val generation = state(playlistId, kind)?.generation ?: return emptyList()
        val found = ids.distinct().chunked(ID_CHUNK.toInt())
            .flatMap { chunk -> q.itemsByIds(playlistId, kind.name, generation, chunk, ::itemRow).executeAsList() }
            .associateBy { it.id }
        return ids.mapNotNull { found[it] }
    }

    @Suppress("LongParameterList")
    private fun itemRow(
        itemId: Long, name: String, categoryId: String?, imageUrl: String?, epgChannelId: String?, hasArchive: Long,
        archiveDays: Long?, containerExt: String?, tmdbId: Long?, position: Long, addedAt: Long?,
    ) = ItemRow(itemId, name, categoryId, imageUrl, epgChannelId, hasArchive == 1L, archiveDays?.toInt(), containerExt, tmdbId, position.toInt(), addedAt)

    /** Décision de l'utilisateur : true = montrer, false = cacher, null = revenir à la règle automatique. */
    fun resetDecisions(playlistId: Long) = q.deleteDecisionsForPlaylist(playlistId)

    fun setDecision(playlistId: Long, kind: CatalogKind, categoryId: String, visible: Boolean?) {
        if (visible == null) {
            q.deleteDecision(playlistId, kind.name, categoryId)
        } else {
            q.upsertDecision(playlistId, kind.name, categoryId, if (visible) 1L else 0L)
        }
    }

    /** Recalcule la langue des catégories de la génération courante (après une modification des règles). */
    fun updateCategoryLanguages(playlistId: Long, kind: CatalogKind, languageOf: (String) -> String?) {
        val generation = state(playlistId, kind)?.generation ?: return
        val current = categories(playlistId, kind)
        db.transaction {
            for (category in current) {
                q.updateCategoryLanguage(languageOf(category.name), playlistId, kind.name, generation, category.id)
            }
        }
    }

    /** L'état est effacé en premier : plus rien n'est visible, le reste est supprimé par lots. */
    fun deletePlaylistData(playlistId: Long) {
        db.transaction {
            q.deleteStatesForPlaylist(playlistId)
            q.deleteDecisionsForPlaylist(playlistId)
            q.deleteCategoriesForPlaylist(playlistId)
        }
        deleteItemsInBatches { limit -> q.rowIdsForPlaylist(playlistId, limit).executeAsList() }
    }

    private fun clearGeneration(playlistId: Long, kind: CatalogKind, generation: Long) {
        deleteItemsInBatches { limit -> q.rowIdsOfGeneration(playlistId, kind.name, generation, limit).executeAsList() }
        q.deleteCategoriesOfGeneration(playlistId, kind.name, generation)
    }

    /** Supprime éléments et entrées de recherche par lots de [DELETE_BATCH] (sous la limite de 999 variables d'Android 8). */
    private fun deleteItemsInBatches(nextRowIds: (Long) -> List<Long>) {
        while (true) {
            val rowIds = nextRowIds(DELETE_BATCH)
            if (rowIds.isEmpty()) return
            db.transaction {
                q.deleteSearchByRowIds(rowIds)
                q.deleteItemsByRowIds(rowIds)
            }
        }
    }

    private companion object {
        const val DELETE_BATCH = 500L
        const val ID_CHUNK = 500L
    }
}
