package app.improvedtv.player.tv

import app.improvedtv.feature.live.tv.TvKey
import app.improvedtv.player.tv.LivePlayerTvKeys.reduce
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Spec 1c, plein écran du direct sur télé. */
class LivePlayerTvKeysTest {
    @Test fun upDownZapWithBanner() {
        val down = reduce(LiveOverlay.NONE, TvKey.DOWN)
        assertEquals(PlayerAction.ZapNext, down.action)
        assertEquals(LiveOverlay.BANNER, down.overlay)
        assertEquals(PlayerAction.ZapPrevious, reduce(LiveOverlay.NONE, TvKey.UP).action)
    }

    @Test fun zappingAgainFromBanner() = assertEquals(PlayerAction.ZapNext, reduce(LiveOverlay.BANNER, TvKey.DOWN).action)

    @Test fun okOpensChannelList() = assertEquals(LiveOverlay.CHANNEL_LIST, reduce(LiveOverlay.NONE, TvKey.CENTER).overlay)

    @Test fun rightOpensActions() = assertEquals(LiveOverlay.ACTIONS, reduce(LiveOverlay.NONE, TvKey.RIGHT).overlay)

    @Test fun menuOpensActions() = assertEquals(LiveOverlay.ACTIONS, reduce(LiveOverlay.NONE, TvKey.MENU).overlay)

    @Test fun backClosesOverlayThenLeaves() {
        assertEquals(LiveOverlay.NONE, reduce(LiveOverlay.ACTIONS, TvKey.BACK).overlay)
        assertEquals(LiveOverlay.ACTIONS, reduce(LiveOverlay.OPTIONS, TvKey.BACK).overlay) // des options, on revient aux icônes
        assertEquals(PlayerAction.Close, reduce(LiveOverlay.NONE, TvKey.BACK).action)
    }

    @Test fun keysInsideOverlaysAreLeftToThem() {
        assertFalse(reduce(LiveOverlay.CHANNEL_LIST, TvKey.DOWN).handled) // la liste se parcourt normalement
        assertFalse(reduce(LiveOverlay.ACTIONS, TvKey.RIGHT).handled)     // d'une icône à l'autre
        assertFalse(reduce(LiveOverlay.OPTIONS, TvKey.CENTER).handled)
    }
}
