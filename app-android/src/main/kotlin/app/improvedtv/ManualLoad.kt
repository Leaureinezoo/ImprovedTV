package app.improvedtv

import app.improvedtv.core.sync.StepProgress
import app.improvedtv.core.sync.StepStatus
import app.improvedtv.core.sync.SyncStep

/**
 * Chargement lancé à la main (révision du 15/12) : il bloque l'app jusqu'au bout. [progress] : chaque étape et son
 * état (les étapes réussies restent acquises quand on réessaie) ; [failure] non nul : échec, en attente de
 * « Réessayer » ou « Playlists ».
 */
data class ManualLoad(
    val playlistId: Long,
    val title: String,
    val progress: Map<SyncStep, StepProgress>,
    val failure: String? = null,
    /** Vrai : la playlist devient active (et l'app s'ouvre) seulement quand tout est chargé (relecture finale I3). */
    val activate: Boolean = false,
) {
    val failedSteps: Set<SyncStep> get() = progress.filterValues { it.status == StepStatus.FAILED }.keys
}
