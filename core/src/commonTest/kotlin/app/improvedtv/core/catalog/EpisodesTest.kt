package app.improvedtv.core.catalog

import app.improvedtv.core.model.Episode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EpisodesTest {
    private val s1e1 = Episode(101, 1, 1, "A", "mkv")
    private val s1e2 = Episode(102, 1, 2, "B", "mkv")
    private val s2e1 = Episode(201, 2, 1, "C", "mkv")
    private val all = listOf(s2e1, s1e2, s1e1) // désordre volontaire

    @Test fun nextInSameSeason() = assertEquals(s1e2, Episodes.next(all, 101))
    @Test fun nextCrossesSeason() = assertEquals(s2e1, Episodes.next(all, 102))

    /** Point de vigilance n° 3 : après le dernier épisode de la dernière saison, rien ne démarre. */
    @Test fun noNextAfterLastEpisode() = assertNull(Episodes.next(all, 201))
    @Test fun unknownEpisodeHasNoNext() = assertNull(Episodes.next(all, 999))

    /** Point de vigilance n° 4 : épisodes sans saison et doublons d'id restent utilisables. */
    @Test fun episodesWithoutSeasonAreGrouped() {
        val messy = listOf(Episode(5, 0, 2, "Deux", null), Episode(4, 0, 1, "Un", null), Episode(4, 0, 1, "Un", null), s1e1)
        val grouped = Episodes.bySeason(messy)
        assertEquals(listOf(0, 1), grouped.map { it.first })
        assertEquals(listOf(4L, 5L), grouped.first().second.map { it.id })
    }
}
