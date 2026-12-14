package app.improvedtv.player

import app.improvedtv.TestApp
import app.improvedtv.core.xtream.OutputFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerSettingsTest {
    private val c = TestApp().container

    @Test
    fun defaultsArePreviewMatchingAndTs() = runTest {
        val settings = PlayerSettings(c.db, c.appScope)
        settings.loaded.await()
        assertEquals(PlayerPrefs(previewEnabled = true, frameRateMatching = true, liveFormat = OutputFormat.TS, aspect = AspectMode.FIT), settings.prefs.value)
    }

    @Test
    fun changesArePersisted() = runTest {
        val first = PlayerSettings(c.db, c.appScope)
        first.update { it.copy(frameRateMatching = false, liveFormat = OutputFormat.M3U8, aspect = AspectMode.FILL) }.join()
        val second = PlayerSettings(c.db, c.appScope)
        second.loaded.await()
        assertEquals(PlayerPrefs(previewEnabled = true, frameRateMatching = false, liveFormat = OutputFormat.M3U8, aspect = AspectMode.FILL), second.prefs.first())
    }
}
