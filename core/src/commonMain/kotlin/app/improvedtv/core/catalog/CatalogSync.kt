package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageDetector
import app.improvedtv.core.language.LanguageRules
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.model.Category
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

data class SyncReport(val kind: CatalogKind, val categoryCount: Int, val itemCount: Int, val durationMs: Long)

/**
 * Recharge le catalogue d'une playlist depuis Xtream. Les listes sont lues en flux et écrites par lots
 * dans une nouvelle génération ; l'ancienne reste lisible jusqu'à la bascule. En cas d'échec d'une sorte,
 * sa génération en cours est effacée, l'ancien contenu est conservé, et l'erreur est relevée.
 * Un seul rechargement à la fois (rechargement automatique au lancement + bouton « Recharger ») : les appels
 * suivants attendent leur tour. Une liste vide ne remplace pas un catalogue qui avait du contenu.
 */
class CatalogSync(
    private val store: CatalogStore,
    private val settings: LanguageSettings,
    private val nowEpochSeconds: () -> Long,
) {
    private val lock = Mutex()

    suspend fun refresh(
        playlistId: Long,
        client: XtreamClient,
        kinds: Set<CatalogKind> = CatalogKind.entries.toSet(),
    ): List<SyncReport> = lock.withLock {
        withContext(Dispatchers.Default) {
            val rules = settings.rules()
            kinds.sortedBy { it.ordinal }.map { kind -> refreshKind(playlistId, client, kind, rules) }
        }
    }

    private suspend fun refreshKind(playlistId: Long, client: XtreamClient, kind: CatalogKind, rules: LanguageRules): SyncReport {
        val started = TimeSource.Monotonic.markNow()
        val previousCount = store.state(playlistId, kind)?.itemCount ?: 0
        val generation = store.beginGeneration(playlistId, kind)
        val categoryCount: Int
        var count = 0
        try {
            val categories = categoriesOf(client, kind)
            categoryCount = categories.size
            store.insertCategories(
                playlistId, kind, generation,
                categories.mapIndexed { index, c -> CategoryRow(c.id, c.name, index, LanguageDetector.detect(c.name, rules)) },
            )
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
            if (count == 0 && previousCount > 0) {
                // Les panneaux Xtream renvoient parfois « [] » (incident, ligne suspendue) : ce n'est pas un catalogue vide.
                throw XtreamException("Liste vide reçue pour ${kind.name} : le catalogue précédent est conservé")
            }
        } catch (e: Throwable) {
            try {
                store.discardGeneration(playlistId, kind, generation)
            } catch (cleanup: Throwable) {
                e.addSuppressed(cleanup) // l'erreur d'origine reste celle qui est relevée
            }
            throw e
        }
        // Bascule : à partir d'ici, la nouvelle génération est le catalogue. On ne l'efface plus jamais en cas d'erreur.
        store.commitGeneration(playlistId, kind, generation, nowEpochSeconds(), count)
        try {
            store.pruneOldGenerations(playlistId, kind)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nettoyage non bloquant : les anciennes générations seront supprimées au prochain rechargement.
        }
        return SyncReport(kind, categoryCount, count, started.elapsedNow().inWholeMilliseconds)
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
