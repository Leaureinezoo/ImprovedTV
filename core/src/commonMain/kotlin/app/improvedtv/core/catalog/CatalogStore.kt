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
                row.position.toLong(),
            )
            val rowId = q.lastInsertRowId().executeAsOne()
            q.insertSearch(TextNormalizer.normalize(row.name), rowId)
        }
    }

    fun commitGeneration(playlistId: Long, kind: CatalogKind, generation: Long, syncedAtEpochSeconds: Long, itemCount: Int) =
        q.upsertState(playlistId, kind.name, generation, syncedAtEpochSeconds, itemCount.toLong())

    fun discardGeneration(playlistId: Long, kind: CatalogKind, generation: Long) = clearGeneration(playlistId, kind, generation)

    /** Efface les générations antérieures à la courante (index de recherche d'abord, il pointe vers les lignes). */
    fun pruneOldGenerations(playlistId: Long, kind: CatalogKind) {
        val current = state(playlistId, kind)?.generation ?: return
        db.transaction {
            q.deleteSearchOlderThan(playlistId, kind.name, current)
            q.deleteItemsOlderThan(playlistId, kind.name, current)
            q.deleteCategoriesOlderThan(playlistId, kind.name, current)
        }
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
        return q.itemsByCategory(playlistId, kind.name, generation, categoryId, limit, offset).executeAsList().map {
            ItemRow(
                id = it.item_id,
                name = it.name,
                categoryId = it.category_id,
                imageUrl = it.image_url,
                epgChannelId = it.epg_channel_id,
                hasArchive = it.has_archive == 1L,
                archiveDays = it.archive_days?.toInt(),
                containerExtension = it.container_ext,
                tmdbId = it.tmdb_id,
                position = it.position.toInt(),
            )
        }
    }

    /** Décision de l'utilisateur : true = montrer, false = cacher, null = revenir à la règle automatique. */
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

    fun deletePlaylistData(playlistId: Long) = db.transaction {
        q.deleteSearchForPlaylist(playlistId)
        q.deleteItemsForPlaylist(playlistId)
        q.deleteCategoriesForPlaylist(playlistId)
        q.deleteDecisionsForPlaylist(playlistId)
        q.deleteStatesForPlaylist(playlistId)
    }

    private fun clearGeneration(playlistId: Long, kind: CatalogKind, generation: Long) = db.transaction {
        q.deleteSearchOfGeneration(playlistId, kind.name, generation)
        q.deleteItemsOfGeneration(playlistId, kind.name, generation)
        q.deleteCategoriesOfGeneration(playlistId, kind.name, generation)
    }
}
