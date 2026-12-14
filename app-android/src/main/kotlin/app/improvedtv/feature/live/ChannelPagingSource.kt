package app.improvedtv.feature.live

import androidx.paging.PagingSource
import androidx.paging.PagingState
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.epg.ProgrammeRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Ligne de la liste du direct : chaîne, nom nettoyé + badge, programme en cours, favori. */
data class ChannelRow(val item: ItemRow, val name: DisplayName, val now: ProgrammeRow?, val isFavorite: Boolean)

/**
 * Pages d'une liste de chaînes, toutes lues dans la même génération du catalogue ([pinnedGeneration]) : pas de doublon
 * ni de trou si un rechargement bascule pendant le défilement. Dès que la génération a changé, la source se déclare
 * invalide et Paging en recrée une sur la nouvelle génération. Clé = position de début (fin pour une page précédente).
 */
class ChannelPagingSource(
    private val pinnedGeneration: Long,
    private val currentGeneration: () -> Long?,
    private val fetch: (generation: Long, offset: Int, limit: Int) -> List<ChannelRow>,
) : PagingSource<Int, ChannelRow>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ChannelRow> = withContext(Dispatchers.IO) {
        if (currentGeneration() != pinnedGeneration) return@withContext LoadResult.Invalid()
        val (start, limit) = when (params) {
            is LoadParams.Prepend -> {
                val end = params.key
                val start = max(0, end - params.loadSize)
                start to end - start
            }
            else -> (params.key ?: 0) to params.loadSize
        }
        val rows = fetch(pinnedGeneration, start, limit)
        LoadResult.Page(
            data = rows,
            prevKey = if (start == 0) null else start,
            nextKey = if (rows.size < limit) null else start + rows.size,
        )
    }

    /** Après invalidation (favori, guide mis à jour, nouvelle génération) : on recharge autour de ce qui était visible. */
    override fun getRefreshKey(state: PagingState<Int, ChannelRow>): Int? =
        state.anchorPosition?.let { max(0, it - state.config.initialLoadSize / 2) }
}
