package app.improvedtv.core.xtream

/**
 * Format du direct sur Apple TV : AVPlayer ne lit que le M3U8. Null si le fournisseur ne le propose pas ; un fournisseur
 * qui ne renseigne pas les formats permis (liste vide) est essayé en M3U8.
 */
fun appleLiveFormat(allowed: Set<OutputFormat>): OutputFormat? =
    if (allowed.isEmpty() || OutputFormat.M3U8 in allowed) OutputFormat.M3U8 else null
