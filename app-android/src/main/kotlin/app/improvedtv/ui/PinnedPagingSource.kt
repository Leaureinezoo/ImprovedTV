package app.improvedtv.ui

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Pages d'une liste du catalogue (chaînes, affiches), toutes lues dans la même génération : pas de doublon ni de trou
 * si un rechargement bascule pendant le défilement. Dès que la génération a changé, la source se déclare invalide et
 * Paging en recrée une sur la nouvelle génération. Clé = position de début (fin pour une page précédente).
 * Un élément présent deux fois (deux catégories, même id) n'est montré qu'une fois : la clé de ligne est [idOf].
 */
class PinnedPagingSource<T : Any>(
    private val currentGeneration: () -> Long?,
    private val idOf: (T) -> Long,
    private val fetch: (generation: Long, offset: Int, limit: Int) -> List<T>,
) : PagingSource<Int, T>() {

    /** Génération lue au premier chargement (pas à la création : une source créée juste avant une bascule resterait invalide). */
    @Volatile private var pinnedGeneration: Long? = null
    private val shown = HashSet<Long>()

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> = withContext(Dispatchers.IO) {
        val current = currentGeneration() ?: return@withContext LoadResult.Page(emptyList(), null, null)
        val pinned = pinnedGeneration ?: current.also { pinnedGeneration = it }
        if (current != pinned) return@withContext LoadResult.Invalid()
        val (start, limit) = when (params) {
            is LoadParams.Prepend -> {
                val end = params.key
                val start = max(0, end - params.loadSize)
                start to end - start
            }
            else -> (params.key ?: 0) to params.loadSize
        }
        val rows = fetch(pinned, start, limit)
        val unique = synchronized(shown) { rows.filter { shown.add(idOf(it)) } }
        LoadResult.Page(
            data = unique,
            prevKey = if (start == 0) null else start,
            nextKey = if (rows.size < limit) null else start + rows.size,
        )
    }

    /**
     * Après invalidation (favori, guide mis à jour, reprise, nouvelle génération) : on recharge à partir de la page où
     * se trouve la ligne affichée. Sans emplacements réservés, anchorPosition compte depuis la première page chargée,
     * pas depuis le début de la liste : c'est la clé de cette page (son début) qui donne la position réelle.
     */
    override fun getRefreshKey(state: PagingState<Int, T>): Int? {
        val anchor = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchor) ?: return null
        return page.prevKey ?: 0
    }
}
