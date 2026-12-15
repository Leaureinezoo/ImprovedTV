package app.improvedtv.core.userdata

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.db.ImprovedTVDatabase

enum class ResumeKind { MOVIE, EPISODE }

/** Épisode d'une série, tel qu'il faut le retrouver et le relancer depuis « Reprendre ». */
data class EpisodeRef(val seriesId: Long, val season: Int, val number: Int, val title: String, val containerExtension: String?)

/** Position de reprise d'un film ou d'un épisode. Terminé à 95 %. */
data class ResumePoint(
    val kind: ResumeKind,
    val itemId: Long,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtEpochSeconds: Long,
    val episode: EpisodeRef?,
) {
    val finished: Boolean get() = durationMs > 0 && positionMs * 100 >= durationMs * 95
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/** Favoris et reprises de lecture (films, épisodes), par playlist ; ils survivent aux rechargements du catalogue. */
class UserDataStore(private val db: ImprovedTVDatabase, private val nowEpochSeconds: () -> Long) {
    private val q = db.userDataQueries

    /** Remettre en favori un élément déjà favori conserve sa date d'ajout. */
    fun setFavorite(playlistId: Long, kind: CatalogKind, itemId: Long, favorite: Boolean) {
        if (favorite) q.addFavorite(playlistId, kind.name, itemId, nowEpochSeconds()) else q.removeFavorite(playlistId, kind.name, itemId)
    }

    /** Du plus récent au plus ancien. */
    fun favorites(playlistId: Long, kind: CatalogKind): List<Long> = q.favorites(playlistId, kind.name).executeAsList()

    fun saveMovieProgress(playlistId: Long, movieId: Long, positionMs: Long, durationMs: Long) =
        q.upsertMovieProgress(playlistId, movieId, positionMs, durationMs, nowEpochSeconds())

    fun saveEpisodeProgress(playlistId: Long, episodeId: Long, ref: EpisodeRef, positionMs: Long, durationMs: Long) =
        q.upsertEpisodeProgress(
            playlistId, episodeId, positionMs, durationMs, nowEpochSeconds(),
            ref.seriesId, ref.season.toLong(), ref.number.toLong(), ref.title, ref.containerExtension,
        )

    fun resumePoint(playlistId: Long, kind: ResumeKind, itemId: Long): ResumePoint? =
        q.progress(playlistId, kind.name, itemId, ::resumePoint).executeAsOneOrNull()

    /** Non terminés, plus récents d'abord ; pour les épisodes, un seul par série (le dernier regardé). */
    fun continueWatching(playlistId: Long, kind: ResumeKind, limit: Int = 20): List<ResumePoint> = when (kind) {
        ResumeKind.MOVIE -> q.continueWatchingMovies(playlistId, limit.toLong(), ::resumePoint).executeAsList()
        ResumeKind.EPISODE -> q.continueWatchingEpisodes(playlistId, limit.toLong(), ::resumePoint).executeAsList()
    }

    /** Reprises des épisodes d'une série, par id d'épisode (marques « entamé » / « vu » de l'écran de la série). */
    fun episodeProgress(playlistId: Long, seriesId: Long): Map<Long, ResumePoint> =
        q.episodeProgressForSeries(playlistId, seriesId, ::resumePoint).executeAsList().associateBy { it.itemId }

    @Suppress("LongParameterList")
    private fun resumePoint(
        kind: String, itemId: Long, positionMs: Long, durationMs: Long, updatedAt: Long,
        seriesId: Long?, season: Long?, episode: Long?, title: String?, containerExt: String?,
    ) = ResumePoint(
        kind = ResumeKind.valueOf(kind),
        itemId = itemId,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAtEpochSeconds = updatedAt,
        episode = seriesId?.let { EpisodeRef(it, season?.toInt() ?: 0, episode?.toInt() ?: 0, title.orEmpty(), containerExt) },
    )

    fun deletePlaylistData(playlistId: Long) = db.transaction {
        q.deleteFavoritesForPlaylist(playlistId)
        q.deleteProgressForPlaylist(playlistId)
    }
}
