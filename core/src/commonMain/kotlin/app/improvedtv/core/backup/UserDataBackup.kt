package app.improvedtv.core.backup

import app.improvedtv.core.db.ImprovedTVDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Copie compacte des données de l'utilisateur (étape 1 Apple TV, tâche 5) : playlists (sans mot de passe : ils sont
 * dans le trousseau, attachés à l'identifiant de la playlist, gardé à l'identique), favoris, reprises, langues gardées,
 * réglages, choix manuels de catégories. Sur Apple TV, elle est gardée dans UserDefaults (~500 Ko permanents) et
 * reconstruit la base si tvOS a vidé le cache.
 */
object UserDataBackup {
    const val VERSION = 1
    const val MAX_BYTES = 400_000

    fun export(db: ImprovedTVDatabase, maxBytes: Int = MAX_BYTES): String {
        val q = db.backupQueries
        val playlists = q.allPlaylists().executeAsList().map {
            arr(it.id, it.name, it.server_url, it.username, it.is_active, it.created_at, it.protection)
        }
        val favorites = q.allFavorites().executeAsList().map { arr(it.playlist_id, it.kind, it.item_id, it.added_at) }.toMutableList()
        val progress = q.allProgress().executeAsList().map {
            arr(it.pid, it.kind, it.item_id, it.position_ms, it.duration_ms, it.updated_at, it.series_id, it.season, it.episode, it.title, it.container_ext)
        }
        val kept = q.allKept().executeAsList().map { JsonPrimitive(it) }
        val settings = JsonObject(q.allSettings().executeAsList().associate { it.key to JsonPrimitive(it.value_) })
        val decisions = q.allDecisions().executeAsList().map { arr(it.playlist_id, it.kind, it.category_id, it.visible) }

        fun render(progressCount: Int, favoriteCount: Int) = JsonObject(
            mapOf(
                "v" to JsonPrimitive(VERSION),
                "playlists" to JsonArray(playlists),
                "favorites" to JsonArray(favorites.take(favoriteCount)),
                "progress" to JsonArray(progress.take(progressCount)),
                "kept" to JsonArray(kept),
                "settings" to settings,
                "decisions" to JsonArray(decisions),
            ),
        ).toString()

        // Trop gros : les reprises les plus anciennes partent d'abord (elles sont triées des plus récentes aux plus
        // anciennes), puis les favoris les plus anciens. Recherche dichotomique du nombre gardé.
        var text = render(progress.size, favorites.size)
        if (text.encodeToByteArray().size <= maxBytes) return text
        var low = 0
        var high = progress.size
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (render(mid, favorites.size).encodeToByteArray().size <= maxBytes) low = mid else high = mid - 1
        }
        text = render(low, favorites.size)
        var favoriteCount = favorites.size
        while (text.encodeToByteArray().size > maxBytes && favoriteCount > 0) {
            favoriteCount = (favoriteCount * 9) / 10
            text = render(0, favoriteCount)
        }
        return text
    }

    /** Reconstruit la base depuis [json] si elle n'a aucune playlist. Faux : rien fait (base remplie ou copie illisible). */
    fun restoreIfEmpty(db: ImprovedTVDatabase, json: String?): Boolean {
        if (json.isNullOrBlank()) return false
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return false
        if (root["v"]?.jsonPrimitive?.int != VERSION) return false
        val q = db.backupQueries
        if (q.countPlaylists().executeAsOne() > 0) return false
        db.transaction {
            root.list("playlists").forEach { p ->
                q.insertPlaylistWithId(p.long(0)!!, p.str(1)!!, p.str(2)!!, p.str(3)!!, p.long(4)!!, p.long(5)!!, p.str(6) ?: "NONE")
            }
            root.list("favorites").forEach { f -> q.insertFavorite(f.long(0)!!, f.str(1)!!, f.long(2)!!, f.long(3)!!) }
            root.list("progress").forEach { r ->
                q.insertProgress(r.long(0)!!, r.str(1)!!, r.long(2)!!, r.long(3)!!, r.long(4)!!, r.long(5)!!, r.long(6), r.long(7), r.long(8), r.str(9), r.str(10))
            }
            val kept = root["kept"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
            if (kept != null) {
                q.deleteKept()
                kept.forEach { q.insertKept(it) }
            }
            root["settings"]?.jsonObject?.forEach { (key, value) -> value.jsonPrimitive.contentOrNull?.let { q.insertSetting(key, it) } }
            root.list("decisions").forEach { d -> q.insertDecision(d.long(0)!!, d.str(1)!!, d.str(2)!!, d.long(3)!!) }
        }
        return true
    }

    private fun arr(vararg values: Any?): JsonArray = JsonArray(
        values.map {
            when (it) {
                null -> JsonNull
                is Number -> JsonPrimitive(it)
                is Boolean -> JsonPrimitive(it)
                else -> JsonPrimitive(it.toString())
            }
        },
    )

    private fun JsonObject.list(key: String): List<JsonArray> = this[key]?.jsonArray?.map { it.jsonArray }.orEmpty()

    private fun JsonArray.long(i: Int): Long? = (getOrNull(i) as? JsonPrimitive)?.let { p -> p.longOrNull ?: p.booleanOrNull?.let { if (it) 1L else 0L } }

    private fun JsonArray.str(i: Int): String? = (getOrNull(i) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

    @Suppress("unused")
    private fun JsonElement.ignore() = Unit
}
