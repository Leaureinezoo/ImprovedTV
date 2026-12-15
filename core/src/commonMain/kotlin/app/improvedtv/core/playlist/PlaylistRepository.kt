package app.improvedtv.core.playlist

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.db.Playlist
import app.improvedtv.core.xtream.XtreamServer
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Protection d'une playlist (révision du 15/12) : code pour la modifier (PROTECTED) ou à chaque accès (PARENTAL). */
enum class ProtectionLevel { NONE, PROTECTED, PARENTAL }

/** Clés du trousseau propres à une playlist : son code (empreinte) et ses essais faux. */
object PlaylistSecrets {
    fun pinKey(playlistId: Long) = "playlist.$playlistId.pin"
    fun attemptsKey(playlistId: Long) = "playlist.$playlistId.pinAttempts"
}

/** Playlist enregistrée. Le mot de passe n'en fait pas partie : il vit dans le trousseau du système. */
data class SavedPlaylist(
    val id: Long,
    val name: String,
    val server: XtreamServer,
    val username: String,
    val isActive: Boolean,
    val protection: ProtectionLevel = ProtectionLevel.NONE,
)

/** Plusieurs playlists enregistrées, au plus une active. La première ajoutée devient active. */
class PlaylistRepository(
    db: ImprovedTVDatabase,
    private val nowEpochSeconds: () -> Long = ::currentEpochSeconds,
) {
    private val queries = db.playlistQueries
    private val transacter = db

    fun add(name: String, server: XtreamServer, username: String): Long = transacter.transactionWithResult {
        val isFirst = queries.countAll().executeAsOne() == 0L
        queries.insert(name, server.baseUrl, username, if (isFirst) 1L else 0L, nowEpochSeconds())
        queries.lastInsertId().executeAsOne()
    }

    fun all(): List<SavedPlaylist> = queries.selectAll().executeAsList().map { it.toSaved() }

    fun active(): SavedPlaylist? = queries.selectActive().executeAsOneOrNull()?.toSaved()

    /** Rend [id] active et désactive les autres. Sans effet si [id] n'existe pas. */
    fun setActive(id: Long) = transacter.transaction {
        if (queries.countById(id).executeAsOne() == 0L) return@transaction
        queries.deactivateAll()
        queries.activate(id)
    }

    fun setProtection(id: Long, level: ProtectionLevel) = queries.setProtection(level.name, id)

    /** Nom, adresse et identifiant (le mot de passe est dans le trousseau, voir PlaylistService). */
    fun update(id: Long, name: String, server: XtreamServer, username: String) = queries.updateDetails(name, server.baseUrl, username, id)

    /** Supprimer la playlist active ne rend aucune autre active : c'est à l'utilisateur de choisir. */
    fun delete(id: Long) = queries.deleteById(id)

    private fun Playlist.toSaved() = SavedPlaylist(
        id, name, XtreamServer(server_url), username, is_active == 1L,
        ProtectionLevel.entries.firstOrNull { it.name == protection } ?: ProtectionLevel.NONE,
    )
}

@OptIn(ExperimentalTime::class)
private fun currentEpochSeconds(): Long = Clock.System.now().epochSeconds
