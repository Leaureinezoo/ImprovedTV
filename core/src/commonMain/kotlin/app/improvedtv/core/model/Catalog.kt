package app.improvedtv.core.model

data class Category(val id: String, val name: String)

/**
 * Chaîne du direct. [epgChannelId] et les infos d'archive sont conservés dès maintenant
 * pour le guide TV et le rattrapage des phases suivantes.
 */
data class LiveChannel(
    val streamId: Long,
    val name: String,
    val categoryId: String?,
    val logoUrl: String?,
    val epgChannelId: String?,
    val hasArchive: Boolean,
    val archiveDays: Int?,
)

/** Film. [tmdbId] est conservé pour les fiches enrichies (TMDB) des phases suivantes. */
data class VodItem(
    val streamId: Long,
    val name: String,
    val categoryId: String?,
    val posterUrl: String?,
    val containerExtension: String?,
    val tmdbId: Long?,
    val addedAtEpochSeconds: Long? = null,
)

/** Série (liste) : saisons et épisodes sont chargés à la demande (XtreamClient.seriesInfo). */
data class SeriesItem(
    val seriesId: Long,
    val name: String,
    val categoryId: String?,
    val coverUrl: String?,
    val tmdbId: Long?,
    val addedAtEpochSeconds: Long? = null,
)

data class Episode(
    val id: Long,
    val season: Int,
    val number: Int,
    val title: String,
    val containerExtension: String?,
    val imageUrl: String? = null,
    val durationMinutes: Int? = null,
)

/** Saisons et épisodes, triés par saison puis par numéro, et la fiche de la série. */
data class SeriesInfo(val seasons: List<Int>, val episodes: List<Episode>, val details: TitleDetails = TitleDetails())

/**
 * Fiche d'un film ou d'une série chez le fournisseur (`get_vod_info`, partie `info` de `get_series_info`). Toute
 * donnée absente, vide ou illisible vaut null : sa ligne disparaît de la fiche.
 */
data class TitleDetails(
    val plot: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val year: Int? = null,
    val durationMinutes: Int? = null,
    val rating: Double? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
)
