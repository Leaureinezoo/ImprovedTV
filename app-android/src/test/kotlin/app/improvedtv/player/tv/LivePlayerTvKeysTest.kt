package app.improvedtv.player.tv

import app.improvedtv.feature.live.tv.TvKey
import app.improvedtv.player.tv.LivePlayerTvKeys.reduce
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Plein écran du direct sur télé, mêmes commandes que l'Apple TV (retours du 18/12). */
class LivePlayerTvKeysTest {
    @Test fun leftRightZapWithBanner() {
        val right = reduce(LiveOverlay.NONE, TvKey.RIGHT)
        assertEquals(PlayerAction.ZapNext, right.action)
        assertEquals(LiveOverlay.BANNER, right.overlay)
        assertEquals(PlayerAction.ZapPrevious, reduce(LiveOverlay.NONE, TvKey.LEFT).action)
    }

    @Test fun zappingAgainFromBannerOrDetails() {
        assertEquals(PlayerAction.ZapNext, reduce(LiveOverlay.BANNER, TvKey.RIGHT).action)
        assertEquals(LiveOverlay.BANNER, reduce(LiveOverlay.DETAILS, TvKey.LEFT).overlay)
    }

    @Test fun okShowsNamesThenSummaryThenHides() {
        assertEquals(LiveOverlay.BANNER, reduce(LiveOverlay.NONE, TvKey.CENTER).overlay)
        assertEquals(LiveOverlay.DETAILS, reduce(LiveOverlay.BANNER, TvKey.CENTER).overlay)
        assertEquals(LiveOverlay.NONE, reduce(LiveOverlay.DETAILS, TvKey.CENTER).overlay)
    }

    @Test fun upOrMenuOpensActions() {
        assertEquals(LiveOverlay.ACTIONS, reduce(LiveOverlay.NONE, TvKey.UP).overlay)
        assertEquals(LiveOverlay.ACTIONS, reduce(LiveOverlay.BANNER, TvKey.MENU).overlay)
    }

    @Test fun downHidesTheBanner() = assertEquals(LiveOverlay.NONE, reduce(LiveOverlay.DETAILS, TvKey.DOWN).overlay)

    @Test fun backClosesOverlayThenLeaves() {
        assertEquals(LiveOverlay.NONE, reduce(LiveOverlay.ACTIONS, TvKey.BACK).overlay)
        assertEquals(LiveOverlay.NONE, reduce(LiveOverlay.DETAILS, TvKey.BACK).overlay)
        assertEquals(LiveOverlay.ACTIONS, reduce(LiveOverlay.OPTIONS, TvKey.BACK).overlay) // des options, on revient aux icônes
        assertEquals(PlayerAction.Close, reduce(LiveOverlay.NONE, TvKey.BACK).action)
    }

    @Test fun keysInsideOverlaysAreLeftToThem() {
        assertFalse(reduce(LiveOverlay.ACTIONS, TvKey.RIGHT).handled) // d'une icône à l'autre
        assertFalse(reduce(LiveOverlay.ACTIONS, TvKey.CENTER).handled)
        assertFalse(reduce(LiveOverlay.OPTIONS, TvKey.CENTER).handled)
    }
}
