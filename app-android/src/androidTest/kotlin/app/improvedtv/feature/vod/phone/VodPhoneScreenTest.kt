package app.improvedtv.feature.vod.phone

import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.core.userdata.ResumeKind
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Films sur téléphone (phase 1c-2) : grille, reprise, lecteur (±10 s par double appui), reprise enregistrée. */
@RunWith(AndroidJUnit4::class)
class VodPhoneScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("vod-phone-test.db")
    private var playlistId = 0L

    private fun has(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun showFilms(started: Boolean) {
        playlistId = runBlocking { app.load() }
        if (started) app.container.userData.saveMovieProgress(playlistId, 21, 42_000, 100_000)
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.onNodeWithText("Films").performClick()
        compose.waitUntil(10_000) { has("Intouchables") }
    }

    private fun openPlayerFromStart() {
        compose.onNodeWithText("Intouchables").performClick()
        compose.waitUntil(5_000) { has("Depuis le début") }
        compose.onNodeWithText("Depuis le début").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("vodPlayer")).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread { app.engine.listener?.onFirstFrame() }
    }

    @Test
    fun filmsTabShowsResumeRecentAndGrid() {
        showFilms(started = true)
        assertTrue(has("Reprendre"))
        assertTrue(has("Intouchables"))
    }

    /** Révision 1c (15/12) : un appui ouvre la fiche (mise en page B) ; on lance depuis elle. */
    @Test
    fun posterOpensFicheWithDetailsAndResume() {
        showFilms(started = true)
        compose.onNodeWithText("Intouchables").performClick()
        compose.waitUntil(5_000) { has("Reprendre à 0:42") }
        assertTrue(has("Depuis le début"))
        compose.waitUntil(5_000) { has("Philippe engage Driss.") }
        assertTrue(has("2011 · 1 h 52"))
        assertTrue(app.engine.loads.isEmpty(), "la lecture a démarré sans action")
        compose.onNodeWithText("Reprendre à 0:42").performClick()
        compose.waitUntil(5_000) { app.engine.loads.isNotEmpty() }
        assertTrue(app.engine.loads.last().endsWith("/21.mp4"))
        assertTrue(42_000L in app.engine.seeks)
    }

    /** Révision 1c (15/12) : favori depuis la fiche → catégorie « Favoris » en tête des films. */
    @Test
    fun favoriteFromFicheAddsFavoritesCategory() {
        showFilms(started = false)
        compose.onNodeWithText("Intouchables").performClick()
        compose.waitUntil(5_000) { has("Lecture") }
        compose.onNodeWithContentDescription("Ajouter aux favoris").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Retirer des favoris")).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { has("Favoris") }
    }

    @Test
    fun doubleTapRightSeeksForward() {
        showFilms(started = true)
        openPlayerFromStart()
        app.engine.position = 50_000
        compose.onNodeWithTag("vodPlayer").performTouchInput { doubleClick(centerRight.copy(x = centerRight.x - 20f)) }
        compose.waitUntil(3_000) { app.engine.seeks.lastOrNull() == 60_000L }
    }

    @Test
    fun leavingPlayerSavesProgress() {
        showFilms(started = true)
        openPlayerFromStart()
        app.engine.position = 120_000
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { app.container.userData.resumePoint(playlistId, ResumeKind.MOVIE, 21)?.positionMs == 120_000L }
        assertEquals(120_000L, app.container.userData.resumePoint(playlistId, ResumeKind.MOVIE, 21)?.positionMs)
    }

    /** Retour du Pixel (15/12) : une piste de sous-titres choisie ne s'affichait pas (rien ne dessinait le texte). */
    @Test
    fun subtitlesAreDrawnOverTheVideo() {
        showFilms(started = true)
        openPlayerFromStart()
        compose.runOnUiThread { app.engine.cues.value = listOf(androidx.media3.common.text.Cue.Builder().setText("Bonjour Driss").build()) }
        compose.waitUntil(5_000) { has("Bonjour Driss") }
        compose.runOnUiThread { app.engine.cues.value = emptyList() }
        compose.waitUntil(5_000) { !has("Bonjour Driss") }
    }
}
