package app.improvedtv.player

import androidx.media3.common.text.Cue
import android.view.SurfaceView
import kotlinx.coroutines.flow.StateFlow

enum class TrackKind { AUDIO, TEXT }

/** Piste proposée dans les choix « Audio » et « Sous-titres ». [id] : « groupe:piste » dans les pistes en cours. */
data class TrackOption(val id: String, val label: String, val selected: Boolean, val supported: Boolean)

/**
 * Ce dont [PlayerController] a besoin du lecteur : ouvrir un flux, changer de surface sans le rouvrir, et être prévenu
 * de la première image, des erreurs et des pistes audio. ExoPlayer en production ([ExoPlayerEngine]), simulé en test.
 */
interface PlaybackEngine {
    interface Listener {
        fun onFirstFrame()

        /** Fin du flux : fin d'un film ou d'un épisode, coupure pour le direct. */
        fun onEnded()

        /** [code] : nom du code d'erreur seulement — le message peut contenir l'URL, donc les identifiants. */
        fun onError(code: String)
        fun onAudioSupport(hasAudio: Boolean, anySupported: Boolean)
    }

    var listener: Listener?
    /** [playWhenReady] faux : ouvert en pause (film mis en pause avant le passage en arrière-plan). */
    fun load(url: String, playWhenReady: Boolean = true)
    fun play()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun positionMs(): Long

    /** 0 tant que la durée est inconnue (direct, début du chargement). */
    fun durationMs(): Long

    /** Lecture en cours (ni en pause, ni en chargement, ni terminée). */
    val playing: StateFlow<Boolean>

    /** Sous-titres à afficher maintenant (texte ou image), vides sans piste de sous-titres choisie. */
    val cues: StateFlow<List<Cue>>
    fun attach(surface: SurfaceView?)

    /** Retire [surface] si c'est encore elle qui affiche la vidéo (une autre a pu prendre le relais entre-temps). */
    fun detach(surface: SurfaceView?)

    /** Cadence du contenu : déclarée par le flux, sinon mesurée sur les images (le TS ne la déclare pas). */
    fun estimatedFps(): Float?

    val techInfo: StateFlow<TechInfo>

    /** Proportion largeur / hauteur de l'image (pixels non carrés compris), null tant qu'elle est inconnue. */
    val videoAspect: StateFlow<Float?>

    val tracks: StateFlow<Map<TrackKind, List<TrackOption>>>

    /** [id] null : sous-titres désactivés (ou retour au choix automatique pour l'audio). */
    fun selectTrack(kind: TrackKind, id: String?)
}
