package app.improvedtv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * Reprises des films et épisodes : position enregistrée toutes les [periodMs] pendant la lecture, à la pause, à l'arrêt,
 * au passage en arrière-plan et à la fin (position = durée, donc « terminé »). Le direct n'est jamais enregistré.
 * [save] est appelé sur le fil du [scope] (le fil principal) : il doit écrire en base ailleurs. Son dernier argument,
 * `final`, est faux pour l'enregistrement périodique : la reprise est écrite sans faire relire les écrans (sur la box
 * 2 Go, une relecture des listes toutes les 10 s pendant la lecture coûterait pour rien).
 */
class ProgressSaver(
    scope: CoroutineScope,
    private val player: PlayerController,
    private val save: (NowPlaying, Long, Long, Boolean) -> Unit,
    periodMs: Long = 10_000,
) {
    init {
        player.progressSink = ProgressSink { item, position, duration -> if (item.kind != PlayKind.LIVE) save(item, position, duration, true) }
        scope.launch {
            while (true) {
                delay(periodMs)
                if (player.playing.value) saveCurrent(final = false)
            }
        }
        scope.launch { player.playing.drop(1).filter { !it }.collect { saveCurrent(final = true) } }
    }

    private fun saveCurrent(final: Boolean) {
        val item = player.nowPlaying.value?.takeIf { it.kind != PlayKind.LIVE } ?: return
        val duration = player.durationMs()
        if (duration <= 0) return
        save(item, player.positionMs(), duration, final)
    }
}
