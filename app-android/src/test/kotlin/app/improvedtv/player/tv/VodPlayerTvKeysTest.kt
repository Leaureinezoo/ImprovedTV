package app.improvedtv.player.tv

import app.improvedtv.feature.live.tv.TvKey
import app.improvedtv.player.tv.VodPlayerTvKeys.reduce
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Films et séries sur télé : OK = pause/lecture, gauche/droite = −10/+10 s, plus vite en maintenant ; haut = boutons,
 * bas = barre seule, comme le direct et l'Apple TV (retour du 20/12).
 */
class VodPlayerTvKeysTest {
    @Test fun okTogglesPauseAndShowsProgress() {
        val t = reduce(VodOverlay.NONE, TvKey.CENTER, 0)
        assertEquals(VodAction.TogglePause, t.action)
        assertEquals(VodOverlay.PROGRESS, t.overlay)
        assertEquals(VodAction.TogglePause, reduce(VodOverlay.PROGRESS, TvKey.CENTER, 0).action)
    }

    @Test fun leftRightSeekAndAccelerate() {
        assertEquals(VodAction.SeekBy(-10_000), reduce(VodOverlay.NONE, TvKey.LEFT, 0).action)
        assertEquals(VodAction.SeekBy(30_000), reduce(VodOverlay.NONE, TvKey.RIGHT, 5).action)
        assertEquals(VodOverlay.PROGRESS, reduce(VodOverlay.NONE, TvKey.RIGHT, 0).overlay)
    }

    /** Au démarrage la barre de progression est affichée : gauche/droite doivent avancer, pas déplacer un focus. */
    @Test fun progressBarShownStillSeeks() {
        assertEquals(VodAction.SeekBy(10_000), reduce(VodOverlay.PROGRESS, TvKey.RIGHT, 0).action)
        assertEquals(VodAction.SeekBy(-60_000), reduce(VodOverlay.PROGRESS, TvKey.LEFT, 9).action)
    }

    @Test fun upAndMenuShowControls() {
        assertEquals(VodOverlay.CONTROLS, reduce(VodOverlay.NONE, TvKey.UP, 0).overlay)
        assertEquals(VodOverlay.CONTROLS, reduce(VodOverlay.PROGRESS, TvKey.UP, 0).overlay)
        assertEquals(VodOverlay.CONTROLS, reduce(VodOverlay.NONE, TvKey.MENU, 0).overlay)
    }

    @Test fun downShowsTheProgressBarOnly() = assertEquals(VodOverlay.PROGRESS, reduce(VodOverlay.NONE, TvKey.DOWN, 0).overlay)

    @Test fun keysInsideControlsAreLeftToThemExceptDown() {
        assertFalse(reduce(VodOverlay.CONTROLS, TvKey.LEFT, 0).handled)
        assertFalse(reduce(VodOverlay.CONTROLS, TvKey.CENTER, 0).handled)
        assertFalse(reduce(VodOverlay.CONTROLS, TvKey.UP, 0).handled)
        assertFalse(reduce(VodOverlay.OPTIONS, TvKey.DOWN, 0).handled)
        assertEquals(VodOverlay.PROGRESS, reduce(VodOverlay.CONTROLS, TvKey.DOWN, 0).overlay)
    }

    @Test fun backClosesThenLeaves() {
        assertEquals(VodOverlay.CONTROLS, reduce(VodOverlay.OPTIONS, TvKey.BACK, 0).overlay)
        assertEquals(VodOverlay.NONE, reduce(VodOverlay.CONTROLS, TvKey.BACK, 0).overlay)
        assertEquals(VodOverlay.NONE, reduce(VodOverlay.PROGRESS, TvKey.BACK, 0).overlay)
        assertEquals(VodAction.Close, reduce(VodOverlay.NONE, TvKey.BACK, 0).action)
    }
}
