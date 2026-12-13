package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageDetector
import app.improvedtv.core.language.LanguageRules
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.model.Category
import app.improvedtv.core.xtream.XtreamClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

data class SyncReport(val kind: CatalogKind, val categoryCount: Int, val itemCount: Int, val durationMs: Long)

/**
 * Recharge le catalogue d'une playlist depuis Xtream. Les listes sont lues en flux et écrites par lots
 * dans une nouvelle génération ; l'ancienne reste lisible jusqu'à la bascule. En cas d'échec d'une sorte,
 * sa génération en cours est effacée, l'ancien contenu est conservé, et l'erreur est relevée.
 */
class CatalogSync(
    private val store: CatalogStore,
    private val settings: LanguageSettings,
    private val nowEpochSeconds: () -> Long,
) {
    suspend fun refresh(
        playlistId: Long,
        client: XtreamClient,
        kinds: Set<CatalogKind> = CatalogKind.entries.toSet(),
    ): List<SyncReport> = withContext(Dispatchers.Default) {
        val rules = settings.rules()
        kinds.sortedBy { it.ordinal }.map { kind -> refreshKind(playlistId, client, kind, rules) }
    }

    private suspend fun refreshKind(playlistId: Long, client: XtreamClient, kind: CatalogKind, rules: LanguageRules): SyncReport {
        val started = TimeSource.Monotonic.markNow()
        val generation = store.beginGeneration(playlistId, kind)
        try {
            val categories = categoriesOf(client, kind)
            store.insertCategories(
                playlistId, kind, generation,
                categories.mapIndexed { index, c -> CategoryRow(c.id, c.name, index, LanguageDetector.detect(c.name, rules)) },
            )
            var count = 0
            val batch = ArrayList<ItemRow>(BATCH_SIZE)
            itemsOf(client, kind).collect { row ->
                batch += row.copy(position = count)
                count++
                if (batch.size >= BATCH_SIZE) {
                    store.insertItems(playlistId, kind, generation, batch)
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) store.insertItems(playlistId, kind, generation, batch)
            store.commitGeneration(playlistId, kind, generation, nowEpochSeconds(), count)
            store.pruneOldGenerations(playlistId, kind)
            return SyncReport(kind, categories.size, count, started.elapsedNow().inWholeMilliseconds)
        } catch (e: Throwable) {
            store.discardGeneration(playlistId, kind, generation)
            throw e
        }
    }

    private suspend fun categoriesOf(client: XtreamClient, kind: CatalogKind): List<Category> = when (kind) {
        CatalogKind.LIVE -> client.liveCategories()
        CatalogKind.MOVIE -> client.vodCategories()
        CatalogKind.SERIES -> client.seriesCategories()
    }

    private fun itemsOf(client: XtreamClient, kind: CatalogKind): Flow<ItemRow> = when (kind) {
        CatalogKind.LIVE -> client.liveStreamsFlow().map {
            ItemRow(it.streamId, it.name, it.categoryId, it.logoUrl, it.epgChannelId, it.hasArchive, it.archiveDays, null, null, 0)
        }
        CatalogKind.MOVIE -> client.vodStreamsFlow().map {
            ItemRow(it.streamId, it.name, it.categoryId, it.posterUrl, null, false, null, it.containerExtension, it.tmdbId, 0)
        }
        CatalogKind.SERIES -> client.seriesFlow().map {
            ItemRow(it.seriesId, it.name, it.categoryId, it.coverUrl, null, false, null, null, it.tmdbId, 0)
        }
    }

    private companion object {
        const val BATCH_SIZE = 2_000
    }
}
