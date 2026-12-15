package app.improvedtv.player

/** Pas de déplacement quand on maintient gauche / droite (spec 1c) : 10 s, puis 30 s, puis 60 s. */
object SeekAccelerator {
    fun stepMs(repeatCount: Int): Long = when {
        repeatCount < 3 -> 10_000L
        repeatCount < 8 -> 30_000L
        else -> 60_000L
    }
}
