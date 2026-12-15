package app.improvedtv.core.xtream

import app.improvedtv.core.model.TitleDetails
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Lecture tolérante des fiches (`info` de `get_vod_info` et `get_series_info`) : les fournisseurs mélangent nombres
 * et textes, tableaux et textes simples, et laissent des champs vides. Rien ici ne lève d'erreur.
 */
internal object TitleDetailsParser {
    fun parse(info: JsonElement?): TitleDetails {
        val o = info as? JsonObject ?: return TitleDetails()
        return TitleDetails(
            plot = o.text("plot", "description"),
            genre = o.text("genre"),
            cast = o.text("cast", "actors"),
            director = o.text("director"),
            year = o.text("releasedate", "release_date", "releaseDate", "year")?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 },
            durationMinutes = durationMinutes(o),
            rating = o.text("rating")?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 },
            posterUrl = o.text("movie_image", "cover_big", "cover"),
            backdropUrl = when (val b = o["backdrop_path"]) {
                is JsonArray -> b.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                is JsonPrimitive -> b.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
                else -> null
            },
        )
    }

    /** Image et durée d'un épisode (`info` de l'épisode, objet ou tableau vide). */
    fun episodeExtras(episode: JsonElement): Pair<String?, Int?> {
        val info = (episode as? JsonObject)?.get("info") as? JsonObject ?: return null to null
        return info.text("movie_image", "cover_big") to durationMinutes(info)
    }

    /** `duration_secs` (nombre de secondes), sinon `duration` au format « 01:52:00 ». */
    private fun durationMinutes(o: JsonObject): Int? {
        o.text("duration_secs")?.toLongOrNull()?.takeIf { it > 0 }?.let { return (it / 60).toInt() }
        val parts = o.text("duration")?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
        val minutes = when (parts.size) {
            3 -> parts[0] * 60 + parts[1]
            2 -> parts[0]
            else -> return null
        }
        return minutes.takeIf { it > 0 }
    }

    private fun JsonObject.text(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }
}
