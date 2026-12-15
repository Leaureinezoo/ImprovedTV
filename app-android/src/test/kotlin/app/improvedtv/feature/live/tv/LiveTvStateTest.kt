package app.improvedtv.feature.live.tv

import app.improvedtv.feature.live.tv.LiveTvKeys.channelClicked
import app.improvedtv.feature.live.tv.LiveTvKeys.reduce
import app.improvedtv.feature.live.tv.LiveTvKeys.videoClicked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Spec 1c, direct sur télé : naviguer ne lance rien ; OK sur une chaîne = aperçu + focus vidéo ; OK sur la vidéo =
 * plein écran. Revue finale C1 : OK appartient à l'élément qui a le focus (chaîne, vidéo, bouton, engrenage), jamais
 * à l'écran entier ; la racine ne gère que gauche / droite, et retour passe par le gestionnaire de retour d'Android.
 */
class LiveTvStateTest {
    private fun onChannels(highlighted: Long, previewing: Long? = null, previewEnabled: Boolean = true) =
        LiveTvState(TvFocus.CHANNELS, highlighted, previewing, previewEnabled)

    private fun onVideo(previewing: Long) = LiveTvState(TvFocus.SHEET_VIDEO, previewing, previewing)

    @Test fun navigatingStartsNothing() {
        val t = reduce(onChannels(1), TvKey.DOWN)
        assertEquals(TvAction.None, t.action)
        assertFalse(t.handled) // la liste déplace elle-même le focus
    }

    @Test fun centerIsLeftToTheFocusedElement() {
        for (focus in TvFocus.entries) assertFalse(reduce(LiveTvState(focus, 1, 1), TvKey.CENTER).handled, "$focus")
    }

    @Test fun headerLeavesEveryKeyToCompose() {
        for (key in TvKey.entries) assertFalse(reduce(LiveTvState(TvFocus.HEADER, 1, null), key).handled, "$key")
    }

    @Test fun firstOkStartsPreviewAndFocusesVideo() {
        val t = channelClicked(onChannels(1), 1)
        assertEquals(TvAction.StartPreview(1), t.action)
        assertEquals(TvFocus.SHEET_VIDEO, t.state.focus)
        assertEquals(1L, t.state.previewing)
    }

    @Test fun clickedChannelWinsOverAStaleHighlight() = assertEquals(TvAction.StartPreview(2), channelClicked(onChannels(1), 2).action)

    @Test fun okOnVideoOpensFullscreen() = assertEquals(TvAction.OpenFullscreen(1), videoClicked(onVideo(previewing = 1)).action)

    @Test fun okOnVideoWithoutPreviewDoesNothing() = assertEquals(TvAction.None, videoClicked(onChannels(1)).action)

    @Test fun downFromVideoGoesToButtons() = assertEquals(TvFocus.SHEET_BUTTONS, reduce(onVideo(previewing = 1), TvKey.DOWN).state.focus)

    @Test fun backFromSheetKeepsPreview() {
        val t = reduce(onVideo(previewing = 1), TvKey.BACK)
        assertEquals(TvFocus.CHANNELS, t.state.focus)
        assertEquals(1L, t.state.previewing)
        assertEquals(TvAction.None, t.action)
    }

    @Test fun leftFromSheetKeepsPreview() = assertEquals(TvFocus.CHANNELS, reduce(onVideo(previewing = 1), TvKey.LEFT).state.focus)

    @Test fun okOnAnotherChannelStartsNewPreview() = assertEquals(TvAction.StartPreview(2), channelClicked(onChannels(2, previewing = 1), 2).action)

    @Test fun okOnPreviewedChannelJustFocusesVideo() {
        val t = channelClicked(onChannels(1, previewing = 1), 1)
        assertEquals(TvAction.None, t.action)
        assertEquals(TvFocus.SHEET_VIDEO, t.state.focus)
    }

    @Test fun previewDisabledOkGoesFullscreen() = assertEquals(TvAction.OpenFullscreen(1), channelClicked(onChannels(1, previewEnabled = false), 1).action)

    @Test fun leftFromChannelsGoesToCategories() = assertEquals(TvFocus.CATEGORIES, reduce(onChannels(1), TvKey.LEFT).state.focus)

    @Test fun rightFromCategoriesGoesToChannels() = assertEquals(TvFocus.CHANNELS, reduce(LiveTvState(TvFocus.CATEGORIES, 1, null), TvKey.RIGHT).state.focus)

    @Test fun backFromCategoriesLeavesTheApp() = assertFalse(reduce(LiveTvState(TvFocus.CATEGORIES, 1, null), TvKey.BACK).handled)
}
