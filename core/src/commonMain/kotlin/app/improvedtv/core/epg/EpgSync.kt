package app.improvedtv.core.epg

import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.language.LanguageRules
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.GuideUnavailableException
import app.improvedtv.core.xtream.XtreamException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.time.TimeSource

/** [unavailable] : pas de guide chez le fournisseur, ou aucune chaîne montrée qui en ait un ; ce n'est pas une erreur. */
data class EpgSyncReport(val programmeCount: Int, val skippedCount: Int, val durationMs: Long, val unavailable: Boolean = false)

/**
 * Recharge le guide TV d'une playlist : `xmltv.php` est téléchargé en flux dans un fichier temporaire, puis lu
 * en flux. Seuls les programmes des chaînes montrées (filtre des langues) et dans la fenêtre [now − 6 h, now + 48 h]
 * sont gardés, écrits par lots dans une nouvelle génération. Mêmes garanties que le catalogue : un seul rechargement
 * à la fois, rien n'est perdu en cas d'échec, une liste vide ne remplace pas un guide qui avait du contenu.
 * Le fichier temporaire est toujours supprimé. Tant qu'aucune chaîne montrée n'a d'identifiant de guide (catalogue
 * pas encore chargé…), rien n'est téléchargé ni enregistré. Une annulation interrompt la lecture du fichier.
 */
class EpgSync(
    private val db: ImprovedTVDatabase,
    private val store: EpgStore,
    private val settings: LanguageSettings,
    private val cacheDir: Path,
    private val nowEpochSeconds: () -> Long,
    private val fileSystem: FileSystem = SystemFileSystem,
) {
    private val lock = Mutex()

    suspend fun refresh(playlistId: Long, client: XtreamClient): EpgSyncReport = lock.withLock {
        withContext(Dispatchers.IO) { refreshLocked(playlistId, client) }
    }

    private suspend fun refreshLocked(playlistId: Long, client: XtreamClient): EpgSyncReport {
        val started = TimeSource.Monotonic.markNow()
        val now = nowEpochSeconds()
        val shown = db.catalogQueries.shownEpgChannelIds(playlistId, settings.keptLanguages().toList(), if (settings.noLanguageShown()) 1L else 0L)
            .executeAsList()
            .map(EpgIds::normalize)
            .toSet()
        if (shown.isEmpty()) {
            // Aucune chaîne montrée n'a de guide : rien à télécharger ; guide « indisponible » (la playlist reste complète).
            return unavailable(playlistId, now, started)
        }
        val previousCount = store.state(playlistId)?.programmeCount ?: 0
        val coroutine = currentCoroutineContext()
        val file = Path(cacheDir, "xmltv-$playlistId.xml")
        try {
            try {
                client.downloadXmltv(file, fileSystem)
            } catch (e: GuideUnavailableException) {
                return unavailable(playlistId, now, started)
            }
            // Réponse sans contenu (fichier vide ou seulement des espaces) : guide indisponible, pas une erreur.
            if (isBlank(file)) return unavailable(playlistId, now, started)
            val generation = store.beginGeneration(playlistId)
            var count = 0
            val skipped: Int
            try {
                val batch = ArrayList<ProgrammeRow>(BATCH_SIZE)
                // Programme sans heure de fin, par chaîne : il se termine au début du suivant (à défaut, 1 h après).
                val awaitingStop = HashMap<String, XmltvProgramme>()
                // Programmes déjà gardés (chaîne, début) : un doublon du guide n'est enregistré qu'une fois.
                val kept = HashSet<Pair<String, Long>>()
                fun keep(channel: String, programme: XmltvProgramme) {
                    if (programme.stopEpochSeconds <= now - PAST_SECONDS || programme.startEpochSeconds >= now + FUTURE_SECONDS) return
                    if (!kept.add(channel to programme.startEpochSeconds)) return
                    batch += ProgrammeRow(
                        channel, programme.startEpochSeconds, programme.stopEpochSeconds,
                        programme.title, programme.subTitle, programme.description, programme.category,
                    )
                    count++
                    if (batch.size >= BATCH_SIZE) {
                        store.insertProgrammes(playlistId, generation, batch)
                        batch.clear()
                    }
                }
                skipped = fileSystem.source(file).buffered().use { source ->
                    XmltvParser(titleLanguages()).parse(source, checkpoint = { coroutine.ensureActive() }) { programme ->
                        val channel = EpgIds.normalize(programme.channelId)
                        if (channel in shown) {
                            awaitingStop.remove(channel)?.let { previous ->
                                val stop = programme.startEpochSeconds.takeIf { it > previous.startEpochSeconds } ?: previous.stopEpochSeconds
                                keep(channel, previous.copy(stopEpochSeconds = stop))
                            }
                            if (programme.stopDeclared) keep(channel, programme) else awaitingStop[channel] = programme
                        }
                    }
                }
                awaitingStop.forEach { (channel, programme) -> keep(channel, programme) }
                if (batch.isNotEmpty()) store.insertProgrammes(playlistId, generation, batch)
                coroutine.ensureActive() // annulé pendant la lecture : ne pas basculer
                if (count == 0 && previousCount > 0) {
                    // Aucun programme pour les chaînes montrées : le guide précédent est gardé, étape « indisponible »
                    // (un échec ne pourrait jamais être réessayé avec succès).
                    store.discardGeneration(playlistId, generation)
                    return unavailable(playlistId, now, started)
                }
            } catch (e: Throwable) {
                try {
                    store.discardGeneration(playlistId, generation)
                } catch (cleanup: Throwable) {
                    e.addSuppressed(cleanup)
                }
                throw e
            }
            // Bascule : à partir d'ici, la nouvelle génération est le guide. On ne l'efface plus en cas d'erreur.
            store.commitGeneration(playlistId, generation, now, count)
            try {
                store.pruneOldGenerations(playlistId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nettoyage non bloquant : les anciennes générations seront supprimées au prochain rechargement.
            }
            return EpgSyncReport(count, skipped, started.elapsedNow().inWholeMilliseconds)
        } finally {
            fileSystem.delete(file, mustExist = false)
        }
    }

    /** Vrai si [file] est vide ou ne contient que des espaces (lecture jusqu'au premier autre octet). */
    private fun isBlank(file: Path): Boolean = fileSystem.source(file).buffered().use { source ->
        while (!source.exhausted()) {
            val byte = source.readByte().toInt()
            if (byte != ' '.code && byte != '\n'.code && byte != '\r'.code && byte != '\t'.code) return@use false
        }
        true
    }

    /** Guide indisponible : un guide vide est enregistré s'il n'y en a aucun (un guide précédent est gardé). */
    private fun unavailable(playlistId: Long, now: Long, started: TimeSource.Monotonic.ValueTimeMark): EpgSyncReport {
        if (store.state(playlistId) == null) store.commitGeneration(playlistId, store.beginGeneration(playlistId), now, 0)
        return EpgSyncReport(0, 0, started.elapsedNow().inWholeMilliseconds, unavailable = true)
    }

    /** Langue des titres : celles gardées par l'utilisateur, dans l'ordre des règles (français et anglais d'abord). */
    private fun titleLanguages(): List<String> {
        val kept = settings.keptLanguages()
        val ordered = LanguageRules.DEFAULT.languages.map { it.code }.filter { it in kept }
        return (ordered + kept.sorted().filter { it !in ordered }).ifEmpty { listOf("fr", "en") }
    }

    companion object {
        const val PAST_SECONDS: Long = 6 * 3600L
        const val FUTURE_SECONDS: Long = 48 * 3600L
        private const val BATCH_SIZE = 2_000
    }
}
