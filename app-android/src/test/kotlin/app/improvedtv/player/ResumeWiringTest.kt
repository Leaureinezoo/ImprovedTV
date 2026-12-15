package app.improvedtv.player

import app.improvedtv.MainDispatcherRule
import app.improvedtv.TestApp
import app.improvedtv.core.userdata.EpisodeRef
import app.improvedtv.core.userdata.ResumeKind
import app.improvedtv.loadedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Le lecteur de l'app enregistre les reprises en base (film, épisode) et signale le changement aux écrans. */
class ResumeWiringTest {
    @get:Rule val main = MainDispatcherRule()
    private val app = TestApp()
    private val c = app.container

    private suspend fun waitFor(condition: () -> Boolean) = withContext(Dispatchers.IO) {
        repeat(300) { if (condition()) return@withContext; Thread.sleep(10) }
    }

    @Test
    fun stoppingAMovieSavesItsPosition() = runTest {
        val p = app.loadedPlaylist()
        val before = c.resumeVersion.value
        c.player.play(NowPlaying(21, "Intouchables", "http://d.tld/movie/moi/secret/21.mp4", kind = PlayKind.MOVIE))
        app.engine.firstFrame()
        app.engine.position = 600_000
        c.player.stop()
        waitFor { c.userData.resumePoint(p, ResumeKind.MOVIE, 21) != null }
        assertEquals(600_000, c.userData.resumePoint(p, ResumeKind.MOVIE, 21)?.positionMs)
        waitFor { c.resumeVersion.value > before }
        assertTrue(c.resumeVersion.value > before)
    }

    @Test
    fun stoppingAnEpisodeSavesItWithItsSeries() = runTest {
        val p = app.loadedPlaylist()
        val ref = EpisodeRef(30, 1, 2, "Chapitre 2", "mkv")
        c.player.play(NowPlaying(3002, "Lupin", "http://d.tld/series/moi/secret/3002.mkv", kind = PlayKind.EPISODE, episode = ref))
        app.engine.firstFrame()
        app.engine.position = 90_000
        c.player.stop()
        waitFor { c.userData.episodeProgress(p, 30).isNotEmpty() }
        assertEquals(ref, c.userData.episodeProgress(p, 30).getValue(3002).episode)
    }

    /** Relecture finale : une sauvegarde périodique écrit la reprise sans faire relire les écrans. */
    @Test
    fun periodicSaveDoesNotNotifyScreens() = runTest {
        val p = app.loadedPlaylist()
        val before = c.resumeVersion.value
        c.saveProgress(NowPlaying(21, "Intouchables", "http://d.tld/movie/moi/secret/21.mp4", kind = PlayKind.MOVIE), 30_000, 6_000_000, final = false)
        waitFor { c.userData.resumePoint(p, ResumeKind.MOVIE, 21) != null }
        assertEquals(30_000, c.userData.resumePoint(p, ResumeKind.MOVIE, 21)?.positionMs)
        assertEquals(before, c.resumeVersion.value)
    }
}
