package app.improvedtv.player

import app.improvedtv.core.player.AspectMode
import kotlin.test.Test
import kotlin.test.assertEquals

/** Options > Format d'image : taille de la surface vidéo dans l'écran (centrée, rognée par l'écran si elle déborde). */
class VideoFrameTest {
    private val screen = 2400 to 1080 // téléphone en paysage, 20:9

    @Test fun fitKeepsWholePicture() = assertEquals(1920 to 1080, VideoFrame.size(screen.first, screen.second, 16f / 9f, AspectMode.FIT))
    @Test fun fillCoversScreen() = assertEquals(2400 to 1350, VideoFrame.size(screen.first, screen.second, 16f / 9f, AspectMode.FILL))
    @Test fun forcedFourThree() = assertEquals(1440 to 1080, VideoFrame.size(screen.first, screen.second, 16f / 9f, AspectMode.RATIO_4_3))
    @Test fun forcedSixteenNineIgnoresSource() = assertEquals(1920 to 1080, VideoFrame.size(screen.first, screen.second, 4f / 3f, AspectMode.RATIO_16_9))
    @Test fun unknownSourceFillsScreen() = assertEquals(2400 to 1080, VideoFrame.size(screen.first, screen.second, null, AspectMode.FIT))
}
