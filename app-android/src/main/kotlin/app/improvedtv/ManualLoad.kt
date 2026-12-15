package app.improvedtv

import app.improvedtv.core.sync.StepProgress
import app.improvedtv.core.sync.StepStatus
import app.improvedtv.core.sync.SyncStep

/**
 * Chargement lancé à la main (révision du 15/12) : il bloque l'app jusqu'au bout. [progress] : chaque étape et son
 * état (les étapes réussies restent acquises quand on réessaie) ; [failure] non nul : échec, en attente de
 * « Réessayer » ou « Playlists ».
 */
data class ManualLoad(val playlistId: Long, val title: String, val progress: Map<SyncStep, StepProgress>, val failure: String? = null) {
    val failedSteps: Set<SyncStep> get() = progress.filterValues { it.status == StepStatus.FAILED }.keys
}
