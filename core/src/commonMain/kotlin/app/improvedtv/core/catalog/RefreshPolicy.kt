package app.improvedtv.core.catalog

/** Rechargement automatique du catalogue au lancement (spec : au-delà de 12 h). */
object RefreshPolicy {
    const val CATALOG_MAX_AGE_SECONDS: Long = 12 * 3600

    /**
     * Vrai si le catalogue n'a jamais été chargé, est trop ancien, ou porte une date dans le futur
     * (horloge de l'appareil qui a reculé) : dans le doute, on recharge plutôt que de rester bloqué.
     */
    fun catalogNeedsRefresh(state: CatalogStateView?, nowEpochSeconds: Long): Boolean {
        val syncedAt = state?.syncedAtEpochSeconds ?: return true
        if (syncedAt > nowEpochSeconds) return true
        return nowEpochSeconds - syncedAt >= CATALOG_MAX_AGE_SECONDS
    }
}
