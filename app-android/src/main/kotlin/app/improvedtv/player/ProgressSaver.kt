package app.improvedtv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * Reprises des films et épisodes : position enregistrée toutes les [periodMs] pendant la lecture, à la pause, à l'arrêt,
 * au passage en arrière-plan et à la fin (position = durée, donc « terminé »). Le direct n'est jamais enregistré.
 * [save] est appelé sur le fil du [scope] (le fil principal) : il doit écrire en base ailleurs.
 */
class ProgressSaver(
    scope: CoroutineScope,
    private val player: PlayerController,
    private val save: (NowPlaying, Long, Long) -> Unit,
    periodMs: Long = 10_000,
) {
    init {
        player.progressSink = ProgressSink { item, position, duration -> if (item.kind != PlayKind.LIVE) save(item, position, duration) }
        scope.launch {
            while (true) {
                delay(periodMs)
                if (player.playing.value) saveCurrent()
            }
        }
        scope.launch { player.playing.drop(1).filter { !it }.collect { saveCurrent() } }
    }

    private fun saveCurrent() {
        val item = player.nowPlaying.value?.takeIf { it.kind != PlayKind.LIVE } ?: return
        val duration = player.durationMs()
        if (duration <= 0) return
        save(item, player.positionMs(), duration)
    }
}
