package app.improvedtv.core.catalog

import app.improvedtv.core.model.Episode

/** Ordre des épisodes d'une série : par saison puis par numéro, doublons d'id écartés. */
object Episodes {
    private fun ordered(episodes: List<Episode>): List<Episode> =
        episodes.distinctBy { it.id }.sortedWith(compareBy({ it.season }, { it.number }))

    /** Épisode suivant (même saison, puis saison suivante), null après le dernier ou si [currentId] est inconnu. */
    fun next(episodes: List<Episode>, currentId: Long): Episode? {
        val list = ordered(episodes)
        val index = list.indexOfFirst { it.id == currentId }
        return if (index < 0) null else list.getOrNull(index + 1)
    }

    /** Saisons dans l'ordre ; les épisodes sans saison (0) forment leur propre groupe, en tête. */
    fun bySeason(episodes: List<Episode>): List<Pair<Int, List<Episode>>> =
        ordered(episodes).groupBy { it.season }.toList().sortedBy { it.first }
}
