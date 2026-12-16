package app.improvedtv.core.player

import app.improvedtv.core.catalog.TestDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import app.improvedtv.core.xtream.OutputFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerSettingsTest {
    private val db = TestDatabase().db
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Test
    fun defaultsArePreviewMatchingAndTs() = runTest {
        val settings = PlayerSettings(db, scope)
        settings.loaded.await()
        assertEquals(PlayerPrefs(previewEnabled = true, frameRateMatching = true, liveFormat = OutputFormat.TS, aspect = AspectMode.FIT), settings.prefs.value)
    }

    @Test
    fun changesArePersisted() = runTest {
        val first = PlayerSettings(db, scope)
        first.update { it.copy(frameRateMatching = false, liveFormat = OutputFormat.M3U8, aspect = AspectMode.FILL) }.join()
        val second = PlayerSettings(db, scope)
        second.loaded.await()
        assertEquals(PlayerPrefs(previewEnabled = true, frameRateMatching = false, liveFormat = OutputFormat.M3U8, aspect = AspectMode.FILL), second.prefs.first())
    }

    /** Retour du Pixel (15/12) : taille, couleur des lettres et fond des sous-titres, retenus d'un lancement à l'autre. */
    @Test
    fun subtitleStyleIsPersisted() = runTest {
        val first = PlayerSettings(db, scope)
        first.loaded.await()
        assertEquals(SubtitlePrefs(SubtitleSize.MEDIUM, SubtitleColor.WHITE, SubtitleBackground.TRANSLUCENT), first.prefs.value.subtitles)
        first.update { it.copy(subtitles = SubtitlePrefs(SubtitleSize.LARGE, SubtitleColor.YELLOW, SubtitleBackground.NONE)) }.join()
        val second = PlayerSettings(db, scope)
        second.loaded.await()
        assertEquals(SubtitlePrefs(SubtitleSize.LARGE, SubtitleColor.YELLOW, SubtitleBackground.NONE), second.prefs.value.subtitles)
    }
}
