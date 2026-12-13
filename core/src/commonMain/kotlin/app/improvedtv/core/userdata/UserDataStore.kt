package app.improvedtv.core.userdata

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.db.ImprovedTVDatabase

data class PlaybackProgress(
    val kind: CatalogKind,
    val itemId: Long,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtEpochSeconds: Long,
)

/** Favoris et reprises de lecture, par playlist ; ils survivent aux rechargements du catalogue. */
class UserDataStore(private val db: ImprovedTVDatabase, private val nowEpochSeconds: () -> Long) {
    private val q = db.userDataQueries

    /** Remettre en favori un élément déjà favori conserve sa date d'ajout. */
    fun setFavorite(playlistId: Long, kind: CatalogKind, itemId: Long, favorite: Boolean) {
        if (favorite) q.addFavorite(playlistId, kind.name, itemId, nowEpochSeconds()) else q.removeFavorite(playlistId, kind.name, itemId)
    }

    /** Du plus récent au plus ancien. */
    fun favorites(playlistId: Long, kind: CatalogKind): List<Long> = q.favorites(playlistId, kind.name).executeAsList()

    fun saveProgress(playlistId: Long, kind: CatalogKind, itemId: Long, positionMs: Long, durationMs: Long) =
        q.upsertProgress(playlistId, kind.name, itemId, positionMs, durationMs, nowEpochSeconds())

    fun progress(playlistId: Long, kind: CatalogKind, itemId: Long): PlaybackProgress? =
        q.progress(playlistId, kind.name, itemId) { k, id, position, duration, updated ->
            PlaybackProgress(CatalogKind.valueOf(k), id, position, duration, updated)
        }.executeAsOneOrNull()

    /** Lectures entamées et non terminées (< 95 %), plus récentes d'abord. */
    fun continueWatching(playlistId: Long, limit: Int = 20): List<PlaybackProgress> =
        q.continueWatching(playlistId, limit.toLong()) { k, id, position, duration, updated ->
            PlaybackProgress(CatalogKind.valueOf(k), id, position, duration, updated)
        }.executeAsList()

    fun deletePlaylistData(playlistId: Long) = db.transaction {
        q.deleteFavoritesForPlaylist(playlistId)
        q.deleteProgressForPlaylist(playlistId)
    }
}
