package app.improvedtv.core.player

/** Où la vidéo est affichée : aperçu dans la fiche de la chaîne (télé) ou plein écran. */
enum class ViewMode { PREVIEW, FULLSCREEN }

/**
 * Calage de cadence (spec 1c) : la fréquence de la télé ne change jamais pendant l'aperçu (les trois colonnes ne
 * doivent pas clignoter) ; elle bascule au passage en plein écran, puis reste telle quelle au retour à la liste.
 * Réglage désactivé : retour au mode d'origine, jamais de bascule.
 */
object FrameRatePolicy {
    /** Mode d'affichage à demander, ou null pour ne rien changer. */
    fun target(
        mode: ViewMode,
        enabled: Boolean,
        fps: Float?,
        current: DisplayModeInfo,
        modes: List<DisplayModeInfo>,
        original: DisplayModeInfo,
    ): DisplayModeInfo? = when {
        mode == ViewMode.PREVIEW -> null
        !enabled -> original.takeIf { it.modeId != current.modeId }
        fps == null -> null
        else -> DisplayModeSelector.choose(modes, current, fps)
    }
}
