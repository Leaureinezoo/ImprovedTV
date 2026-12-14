package app.improvedtv.core.catalog

/** Chaîne suivante ou précédente dans la catégorie en cours, en bouclant aux extrémités. */
object Zapper {
    /** Null si la liste est vide ; si [current] n'y est plus, on repart de la première chaîne. */
    fun next(ids: List<Long>, current: Long): Long? = neighbour(ids, current, +1)

    fun previous(ids: List<Long>, current: Long): Long? = neighbour(ids, current, -1)

    private fun neighbour(ids: List<Long>, current: Long, step: Int): Long? {
        if (ids.isEmpty()) return null
        val index = ids.indexOf(current)
        if (index < 0) return ids.first()
        return ids[(index + step).mod(ids.size)]
    }
}
