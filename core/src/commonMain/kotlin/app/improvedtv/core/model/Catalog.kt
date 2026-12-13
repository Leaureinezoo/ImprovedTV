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
)
