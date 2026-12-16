package app.improvedtv.core.player

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.xtream.OutputFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Réglages > Lecteur : aperçu (télé), calage de cadence, format du direct (TS par défaut), sous-titres. */
data class PlayerPrefs(
    val previewEnabled: Boolean = true,
    val frameRateMatching: Boolean = true,
    val liveFormat: OutputFormat = OutputFormat.TS,
    val aspect: AspectMode = AspectMode.FIT,
    val subtitles: SubtitlePrefs = SubtitlePrefs(),
)

/** Taille des sous-titres, en part de la hauteur de l'image (Moyen = valeur par défaut de Media3). */
enum class SubtitleSize(val label: String, val fraction: Float) {
    SMALL("Petit", 0.04f),
    MEDIUM("Moyen", 0.0533f),
    LARGE("Grand", 0.07f),
}

enum class SubtitleColor(val label: String, val argb: Long) {
    WHITE("Blanc", 0xFFFFFFFF),
    YELLOW("Jaune", 0xFFFFE135),
    GREEN("Vert", 0xFF7CFC8A),
    CYAN("Cyan", 0xFF6FE6FF),
}

/** [argb] null : pas de fond (les lettres ont alors un contour sombre pour rester lisibles). */
enum class SubtitleBackground(val label: String, val argb: Long?) {
    TRANSLUCENT("Noir transparent", 0xAA000000),
    BLACK("Noir", 0xFF000000),
    GREY("Gris", 0xCC3A3D44),
    NONE("Aucun", null),
}

/** Retour du Pixel (15/12) : Réglages > Lecteur > Sous-titres. */
data class SubtitlePrefs(
    val size: SubtitleSize = SubtitleSize.MEDIUM,
    val color: SubtitleColor = SubtitleColor.WHITE,
    val background: SubtitleBackground = SubtitleBackground.TRANSLUCENT,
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
            subtitles = SubtitlePrefs(
                size = get(SUB_SIZE)?.let { v -> SubtitleSize.entries.firstOrNull { it.name == v } } ?: defaults.subtitles.size,
                color = get(SUB_COLOR)?.let { v -> SubtitleColor.entries.firstOrNull { it.name == v } } ?: defaults.subtitles.color,
                background = get(SUB_BACKGROUND)?.let { v -> SubtitleBackground.entries.firstOrNull { it.name == v } } ?: defaults.subtitles.background,
            ),
        )
    }

    private fun write(prefs: PlayerPrefs) = db.transaction {
        val q = db.languageQueries
        q.putSetting(PREVIEW, prefs.previewEnabled.toString())
        q.putSetting(MATCHING, prefs.frameRateMatching.toString())
        q.putSetting(LIVE_FORMAT, prefs.liveFormat.name)
        q.putSetting(ASPECT, prefs.aspect.name)
        q.putSetting(SUB_SIZE, prefs.subtitles.size.name)
        q.putSetting(SUB_COLOR, prefs.subtitles.color.name)
        q.putSetting(SUB_BACKGROUND, prefs.subtitles.background.name)
    }

    private companion object {
        const val PREVIEW = "player.preview"
        const val MATCHING = "player.frameRateMatching"
        const val LIVE_FORMAT = "player.liveFormat"
        const val ASPECT = "player.aspect"
        const val SUB_SIZE = "player.subtitles.size"
        const val SUB_COLOR = "player.subtitles.color"
        const val SUB_BACKGROUND = "player.subtitles.background"
    }
}
