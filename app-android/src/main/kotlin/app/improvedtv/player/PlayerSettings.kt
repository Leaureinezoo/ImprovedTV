package app.improvedtv.player

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.xtream.OutputFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Réglages > Lecteur : aperçu (télé), calage de cadence, format du direct (TS par défaut). */
data class PlayerPrefs(
    val previewEnabled: Boolean = true,
    val frameRateMatching: Boolean = true,
    val liveFormat: OutputFormat = OutputFormat.TS,
    val aspect: AspectMode = AspectMode.FIT,
)

/** Stockés dans la table Setting ; lus une fois en arrière-plan, puis gardés en mémoire. */
class PlayerSettings(private val db: ImprovedTVDatabase, private val scope: CoroutineScope) {
    private val _prefs = MutableStateFlow(PlayerPrefs())
    val prefs: StateFlow<PlayerPrefs> = _prefs.asStateFlow()
    private val writes = Mutex()

    val loaded: Deferred<Unit> = scope.async(Dispatchers.IO) { _prefs.value = read() }

    /** Modifie et enregistre ; une modification faite avant la fin de la lecture initiale n'est pas écrasée. */
    fun update(change: (PlayerPrefs) -> PlayerPrefs): Job = scope.launch(Dispatchers.IO) {
        loaded.await()
        writes.withLock { write(_prefs.updateAndGet(change)) }
    }

    private fun read(): PlayerPrefs {
        val q = db.languageQueries
        fun get(key: String) = q.getSetting(key).executeAsOneOrNull()
        val defaults = PlayerPrefs()
        return PlayerPrefs(
            previewEnabled = get(PREVIEW)?.toBooleanStrictOrNull() ?: defaults.previewEnabled,
            frameRateMatching = get(MATCHING)?.toBooleanStrictOrNull() ?: defaults.frameRateMatching,
            liveFormat = get(LIVE_FORMAT)?.let { v -> OutputFormat.entries.firstOrNull { it.name == v } } ?: defaults.liveFormat,
            aspect = get(ASPECT)?.let { v -> AspectMode.entries.firstOrNull { it.name == v } } ?: defaults.aspect,
        )
    }

    private fun write(prefs: PlayerPrefs) = db.transaction {
        val q = db.languageQueries
        q.putSetting(PREVIEW, prefs.previewEnabled.toString())
        q.putSetting(MATCHING, prefs.frameRateMatching.toString())
        q.putSetting(LIVE_FORMAT, prefs.liveFormat.name)
        q.putSetting(ASPECT, prefs.aspect.name)
    }

    private companion object {
        const val PREVIEW = "player.preview"
        const val MATCHING = "player.frameRateMatching"
        const val LIVE_FORMAT = "player.liveFormat"
        const val ASPECT = "player.aspect"
    }
}
