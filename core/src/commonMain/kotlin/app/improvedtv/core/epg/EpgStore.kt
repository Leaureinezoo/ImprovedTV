package app.improvedtv.core.epg

import app.improvedtv.core.db.ImprovedTVDatabase

/** Identifiants de chaîne du guide : comparés sans espaces autour et sans tenir compte de la casse. */
object EpgIds {
    fun normalize(id: String): String = id.trim().lowercase()
}

data class ProgrammeRow(
    val channelId: String,
    val startEpochSeconds: Long,
    val stopEpochSeconds: Long,
    val title: String,
    val subTitle: String?,
    val description: String?,
    val category: String?,
)

data class NowNext(val now: ProgrammeRow?, val next: ProgrammeRow?)

data class EpgStateView(val generation: Long, val syncedAtEpochSeconds: Long?, val programmeCount: Int)

/**
 * Guide TV SQLite par playlist, écrit par générations comme le catalogue : un rechargement remplit une nouvelle
 * génération pendant que l'ancienne reste lisible, puis `commitGeneration` bascule. Suppressions par lots.
 */
class EpgStore(private val db: ImprovedTVDatabase) {
    private val q = db.epgQueries

    fun beginGeneration(playlistId: Long): Long {
        val next = (state(playlistId)?.generation ?: 0L) + 1
        clearGeneration(playlistId, next)
        return next
    }

    fun insertProgrammes(playlistId: Long, generation: Long, rows: List<ProgrammeRow>) = db.transaction {
        for (row in rows) {
            q.insertProgramme(
                playlistId, generation, EpgIds.normalize(row.channelId), row.startEpochSeconds, row.stopEpochSeconds,
                row.title, row.subTitle, row.description, row.category,
            )
        }
    }

    fun commitGeneration(playlistId: Long, generation: Long, syncedAtEpochSeconds: Long, programmeCount: Int) =
        q.upsertState(playlistId, generation, syncedAtEpochSeconds, programmeCount.toLong())

    fun discardGeneration(playlistId: Long, generation: Long) = clearGeneration(playlistId, generation)

    fun pruneOldGenerations(playlistId: Long) {
        val current = state(playlistId)?.generation ?: return
        deleteInBatches { limit -> q.idsOlderThan(playlistId, current, limit).executeAsList() }
    }

    fun state(playlistId: Long): EpgStateView? =
        q.stateFor(playlistId).executeAsOneOrNull()?.let { EpgStateView(it.current_generation, it.synced_at, it.programme_count.toInt()) }

    /**
     * Programme en cours (start ≤ now < stop ; en cas de chevauchement, celui qui a commencé le plus tard) et suivant
     * (le premier qui commence après now), pour chaque id demandé. Clés = ids normalisés ; NowNext(null, null) si rien.
     */
    fun nowNext(playlistId: Long, epgChannelIds: Collection<String>, nowEpochSeconds: Long): Map<String, NowNext> {
        val ids = epgChannelIds.map(EpgIds::normalize).distinct()
        val result = ids.associateWith { NowNext(null, null) }.toMutableMap()
        // Une seule transaction : tous les paquets lisent la même génération, même si un rechargement bascule entre-temps.
        return db.transactionWithResult { nowNextLocked(playlistId, ids, result, nowEpochSeconds) }
    }

    private fun nowNextLocked(playlistId: Long, ids: List<String>, result: MutableMap<String, NowNext>, nowEpochSeconds: Long): Map<String, NowNext> {
        val generation = state(playlistId)?.generation ?: return result
        for (chunk in ids.chunked(ID_CHUNK)) {
            val current = q.currentFor(playlistId, generation, chunk, nowEpochSeconds, ::toRow).executeAsList()
                .groupBy { it.channelId }
                .mapValues { (_, rows) -> rows.maxBy { it.startEpochSeconds } }
            val next = q.nextFor(playlistId, generation, chunk, nowEpochSeconds, ::toRow).executeAsList()
                .groupBy { it.channelId }
                .mapValues { (_, rows) -> rows.first() }
            for (id in chunk) result[id] = NowNext(current[id], next[id])
        }
        return result
    }

    /** Programmes d'une chaîne qui chevauchent [from, to[, dans l'ordre. */
    fun programmes(playlistId: Long, epgChannelId: String, fromEpochSeconds: Long, toEpochSeconds: Long): List<ProgrammeRow> {
        val generation = state(playlistId)?.generation ?: return emptyList()
        return q.programmesInRange(playlistId, generation, EpgIds.normalize(epgChannelId), fromEpochSeconds, toEpochSeconds, ::toRow)
            .executeAsList()
    }

    /** Guide périmé : il sera rechargé (en arrière-plan) à la prochaine ouverture de la playlist ; ses programmes restent. */
    fun markStale(playlistId: Long) = q.markStale(playlistId)

    /** L'état est effacé en premier (plus rien n'est visible), puis les programmes par lots. */

    fun deletePlaylistData(playlistId: Long) {
        q.deleteState(playlistId)
        deleteInBatches { limit -> q.idsForPlaylist(playlistId, limit).executeAsList() }
    }

    private fun clearGeneration(playlistId: Long, generation: Long) =
        deleteInBatches { limit -> q.idsOfGeneration(playlistId, generation, limit).executeAsList() }

    private fun deleteInBatches(nextIds: (Long) -> List<Long>) {
        while (true) {
            val ids = nextIds(DELETE_BATCH)
            if (ids.isEmpty()) return
            q.deleteByIds(ids)
        }
    }

    @Suppress("LongParameterList")
    private fun toRow(
        channelId: String, start: Long, stop: Long, title: String, subTitle: String?, description: String?, category: String?,
    ) = ProgrammeRow(channelId, start, stop, title, subTitle, description, category)

    private companion object {
        const val DELETE_BATCH = 500L
        /** Sous la limite de 999 variables SQL d'Android 8 (chaque requête utilise quelques variables en plus). */
        const val ID_CHUNK = 500
    }
}
