package app.improvedtv.core.sync

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.CatalogSync
import app.improvedtv.core.catalog.CatalogSyncException
import app.improvedtv.core.catalog.RefreshPolicy
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.epg.EpgSync
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.XtreamException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Étapes d'un rechargement, dans l'ordre (spec 1c) : le direct pour regarder tout de suite, puis le guide, films, séries. */
enum class SyncStep { LIVE, GUIDE, MOVIES, SERIES }

/** État d'une étape d'un chargement (écran bloquant : étapes cochées une à une, révision du 15/12). */
enum class StepStatus { PENDING, RUNNING, DONE, UNAVAILABLE, FAILED }

/** [reason] : seulement en échec, jamais d'identifiants. */
data class StepProgress(val status: StepStatus, val reason: String? = null)

sealed interface SyncState {
    data object Idle : SyncState

    /** [liveReady] : le direct est chargé. [steps] : les étapes demandées et leur état. */
    data class Running(val step: SyncStep, val liveReady: Boolean, val steps: Map<SyncStep, StepProgress> = emptyMap()) : SyncState

    /** [reason] ne contient jamais d'identifiants. Les étapes réussies restent validées. */
    data class Failed(val reason: String, val steps: Map<SyncStep, StepProgress> = emptyMap()) : SyncState {
        val failedSteps: Set<SyncStep> get() = steps.filterValues { it.status == StepStatus.FAILED }.keys
    }
}

/**
 * Orchestre les rechargements d'une playlist : au lancement selon [RefreshPolicy], ou à la demande.
 * Un seul rechargement à la fois ; la suppression d'une playlist attend la fin du rechargement en cours (même verrou),
 * pour qu'aucune donnée ne soit réécrite après coup. Un échec n'arrête pas les étapes suivantes.
 */
class SyncCoordinator(
    private val playlists: PlaylistService,
    private val catalogSync: CatalogSync,
    private val epgSync: EpgSync,
    private val catalogStore: CatalogStore,
    private val epgStore: EpgStore,
    internal val clientFor: (XtreamCredentials) -> XtreamClient,
    private val nowEpochSeconds: () -> Long,
) {
    private val lock = Mutex()
    private val _state = MutableStateFlow<SyncState>(SyncState.Idle)
    val state: StateFlow<SyncState> = _state.asStateFlow()

    /** Rechargement automatique au lancement : seulement les parties périmées (catalogue 12 h, guide 24 h). */
    suspend fun refreshIfNeeded(playlistId: Long) = run(playlistId) {
        val now = nowEpochSeconds()
        buildSet {
            if (RefreshPolicy.catalogNeedsRefresh(catalogStore.state(playlistId, CatalogKind.LIVE), now)) add(SyncStep.LIVE)
            if (RefreshPolicy.guideNeedsRefresh(epgStore.state(playlistId), now)) add(SyncStep.GUIDE)
            if (RefreshPolicy.catalogNeedsRefresh(catalogStore.state(playlistId, CatalogKind.MOVIE), now)) add(SyncStep.MOVIES)
            if (RefreshPolicy.catalogNeedsRefresh(catalogStore.state(playlistId, CatalogKind.SERIES), now)) add(SyncStep.SERIES)
        }
    }

    /** « Recharger maintenant », et premier chargement d'une nouvelle playlist. */
    suspend fun refreshAll(playlistId: Long) = run(playlistId) { SyncStep.entries.toSet() }

    /** Étapes choisies seulement (premier chargement : le direct seul d'abord, le reste s'il a réussi). */
    suspend fun refresh(playlistId: Long, steps: Set<SyncStep>) = run(playlistId) { steps }

    /** Après un changement des langues gardées : le guide ne contient que les chaînes montrées. */
    suspend fun refreshGuide(playlistId: Long) = run(playlistId) { setOf(SyncStep.GUIDE) }

    /** Chacune des quatre parties a été chargée au moins une fois (guide « indisponible » compris). */
    fun isComplete(playlistId: Long): Boolean =
        CATALOG_KINDS.all { catalogStore.state(playlistId, it) != null } && epgStore.state(playlistId) != null

    /** Date de la partie la plus ancienne d'une playlist complète ; null si elle est incomplète. */
    fun lastLoadedAt(playlistId: Long): Long? {
        if (!isComplete(playlistId)) return null
        val dates = CATALOG_KINDS.map { catalogStore.state(playlistId, it)?.syncedAtEpochSeconds } + epgStore.state(playlistId)?.syncedAtEpochSeconds
        return dates.filterNotNull().minOrNull()
    }

    /** Attend la fin d'un rechargement en cours : sinon il réécrirait des données après la suppression. */
    suspend fun deletePlaylist(playlistId: Long) = lock.withLock {
        withContext(Dispatchers.IO) { playlists.delete(playlistId) }
    }

    private suspend fun run(playlistId: Long, steps: () -> Set<SyncStep>) = lock.withLock {
        withContext(Dispatchers.IO) {
            val todo = steps()
            if (todo.isEmpty()) return@withContext
            val ordered = SyncStep.entries.filter { it in todo }
            val progress = LinkedHashMap<SyncStep, StepProgress>().apply { ordered.forEach { put(it, StepProgress(StepStatus.PENDING)) } }
            val credentials = playlists.credentials(playlistId)
            if (credentials == null) {
                val reason = "Mot de passe introuvable : ressaisis-le dans les playlists."
                _state.value = SyncState.Failed(reason, ordered.associateWith { StepProgress(StepStatus.FAILED, reason) })
                return@withContext
            }
            val client = clientFor(credentials)
            var liveReady = catalogStore.state(playlistId, CatalogKind.LIVE) != null
            val failures = mutableListOf<String>()
            try {
                for (step in ordered) {
                    progress[step] = StepProgress(StepStatus.RUNNING)
                    _state.value = SyncState.Running(step, liveReady, progress.toMap())
                    try {
                        var status = StepStatus.DONE
                        when (step) {
                            SyncStep.LIVE -> catalogSync.refresh(playlistId, client, setOf(CatalogKind.LIVE))
                            SyncStep.GUIDE -> {
                                // Sans direct, aucune chaîne n'est connue : un guide « indisponible » serait faux et
                                // daté du jour ; l'étape échoue pour être refaite avec le direct.
                                if (!liveReady) throw XtreamException("Le direct doit d'abord être chargé")
                                if (epgSync.refresh(playlistId, client).unavailable) status = StepStatus.UNAVAILABLE
                            }
                            SyncStep.MOVIES -> catalogSync.refresh(playlistId, client, setOf(CatalogKind.MOVIE))
                            SyncStep.SERIES -> catalogSync.refresh(playlistId, client, setOf(CatalogKind.SERIES))
                        }
                        progress[step] = StepProgress(status)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val reason = reasonOf(e)
                        failures += reason
                        progress[step] = StepProgress(StepStatus.FAILED, reason)
                    }
                    if (step == SyncStep.LIVE) liveReady = catalogStore.state(playlistId, CatalogKind.LIVE) != null
                }
            } finally {
                _state.value = if (failures.isEmpty()) SyncState.Idle else SyncState.Failed(failures.joinToString(" ; "), progress.toMap())
            }
        }
    }

    private fun reasonOf(e: Exception): String = when (e) {
        is CatalogSyncException -> e.failures.values.joinToString(" ; ")
        is XtreamException -> e.reason
        else -> e.message ?: e::class.simpleName ?: "erreur"
    }

    private companion object {
        val CATALOG_KINDS = listOf(CatalogKind.LIVE, CatalogKind.MOVIE, CatalogKind.SERIES)
    }
}
