package app.improvedtv.core.xtream

import app.improvedtv.core.model.TitleDetails
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Fiche film / série (révision 1c du 15/12) : infos du fournisseur, lues avec tolérance. */
class XtreamDetailsTest {
    @Test
    fun vodInfoParsed() = runTest {
        val body = """{"info":{"movie_image":"http://img.tld/p.jpg","backdrop_path":["http://img.tld/b.jpg"],
            "plot":"Philippe engage Driss.","genre":"Comédie, Drame","cast":"Omar Sy, François Cluzet",
            "director":"Olivier Nakache","releasedate":"2011-11-02","duration_secs":6720,"duration":"01:52:00","rating":"8.5"},
            "movie_data":{"stream_id":21,"container_extension":"mp4"}}"""
        assertEquals(
            TitleDetails(
                plot = "Philippe engage Driss.", genre = "Comédie, Drame", cast = "Omar Sy, François Cluzet",
                director = "Olivier Nakache", year = 2011, durationMinutes = 112, rating = 8.5,
                posterUrl = "http://img.tld/p.jpg", backdropUrl = "http://img.tld/b.jpg",
            ),
            clientReturning(body).vodInfo(21),
        )
    }

    @Test
    fun vodInfoToleratesOddValues() = runTest {
        // Note en nombre, durée seulement en texte, fond en simple texte, champs vides, année à part.
        val body = """{"info":{"rating":7,"duration":"01:30:00","backdrop_path":"http://img.tld/b.jpg","plot":"",
            "cast":" ","genre":null,"year":"1999","cover_big":"http://img.tld/c.jpg"}}"""
        val details = clientReturning(body).vodInfo(5)
        assertEquals(7.0, details.rating)
        assertEquals(90, details.durationMinutes)
        assertEquals("http://img.tld/b.jpg", details.backdropUrl)
        assertEquals(1999, details.year)
        assertEquals("http://img.tld/c.jpg", details.posterUrl)
        assertNull(details.plot)
        assertNull(details.cast)
        assertNull(details.genre)
    }

    @Test
    fun vodInfoWithoutInfoIsEmpty() = runTest {
        assertEquals(TitleDetails(), clientReturning("""{"info":[],"movie_data":{}}""").vodInfo(5))
    }

    @Test
    fun seriesInfoCarriesDetailsAndEpisodeExtras() = runTest {
        val body = """{"info":{"cover":"http://img.tld/s.jpg","plot":"Assane Diop venge son père.","genre":"Policier",
            "releaseDate":"2021-01-08","rating":"7.5","backdrop_path":[]},
            "episodes":{"1":[{"id":"1001","episode_num":1,"title":"Chapitre 1","container_extension":"mkv","season":1,
            "info":{"movie_image":"http://img.tld/e1.jpg","duration_secs":2820}},
            {"id":"1002","episode_num":2,"title":"Chapitre 2","container_extension":"mkv","season":1,"info":[]}]}}"""
        val info = clientReturning(body).seriesInfo(7)
        assertEquals(TitleDetails(plot = "Assane Diop venge son père.", genre = "Policier", year = 2021, rating = 7.5, posterUrl = "http://img.tld/s.jpg"), info.details)
        assertEquals("http://img.tld/e1.jpg", info.episodes[0].imageUrl)
        assertEquals(47, info.episodes[0].durationMinutes)
        assertNull(info.episodes[1].imageUrl)
    }
}
