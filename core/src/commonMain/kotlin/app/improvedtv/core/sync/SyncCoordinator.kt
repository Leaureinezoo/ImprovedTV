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

sealed interface SyncState {
    data object Idle : SyncState

    /** [liveReady] : le direct est chargé, l'app peut s'ouvrir pendant que le reste continue. */
    data class Running(val step: SyncStep, val liveReady: Boolean) : SyncState

    /** [reason] ne contient jamais d'identifiants. Les étapes réussies restent validées. */
    data class Failed(val reason: String) : SyncState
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
    private val clientFor: (XtreamCredentials) -> XtreamClient,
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

    /** Attend la fin d'un rechargement en cours : sinon il réécrirait des données après la suppression. */
    suspend fun deletePlaylist(playlistId: Long) = lock.withLock {
        withContext(Dispatchers.IO) { playlists.delete(playlistId) }
    }

    private suspend fun run(playlistId: Long, steps: () -> Set<SyncStep>) = lock.withLock {
        withContext(Dispatchers.IO) {
            val todo = steps()
            if (todo.isEmpty()) return@withContext
            val credentials = playlists.credentials(playlistId)
            if (credentials == null) {
                _state.value = SyncState.Failed("Mot de passe introuvable : ressaisis-le dans les playlists.")
                return@withContext
            }
            val client = clientFor(credentials)
            var liveReady = catalogStore.state(playlistId, CatalogKind.LIVE) != null
            val failures = mutableListOf<String>()
            try {
                for (step in SyncStep.entries.filter { it in todo }) {
                    _state.value = SyncState.Running(step, liveReady)
                    try {
                        when (step) {
                            SyncStep.LIVE -> catalogSync.refresh(playlistId, client, setOf(CatalogKind.LIVE))
                            SyncStep.GUIDE -> epgSync.refresh(playlistId, client)
                            SyncStep.MOVIES -> catalogSync.refresh(playlistId, client, setOf(CatalogKind.MOVIE))
                            SyncStep.SERIES -> catalogSync.refresh(playlistId, client, setOf(CatalogKind.SERIES))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failures += reasonOf(e)
                    }
                    if (step == SyncStep.LIVE) liveReady = catalogStore.state(playlistId, CatalogKind.LIVE) != null
                }
            } finally {
                _state.value = if (failures.isEmpty()) SyncState.Idle else SyncState.Failed(failures.joinToString(" ; "))
            }
        }
    }

    private fun reasonOf(e: Exception): String = when (e) {
        is CatalogSyncException -> e.failures.values.joinToString(" ; ")
        is XtreamException -> e.reason
        else -> e.message ?: e::class.simpleName ?: "erreur"
    }
}
