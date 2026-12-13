package app.improvedtv.core.catalog

import app.improvedtv.core.epg.EpgStateView

/** Rechargement automatique au lancement (spec : catalogue au-delà de 12 h, guide TV au-delà de 24 h). */
object RefreshPolicy {
    const val CATALOG_MAX_AGE_SECONDS: Long = 12 * 3600
    const val GUIDE_MAX_AGE_SECONDS: Long = 24 * 3600

    fun catalogNeedsRefresh(state: CatalogStateView?, nowEpochSeconds: Long): Boolean =
        isStale(state?.syncedAtEpochSeconds, nowEpochSeconds, CATALOG_MAX_AGE_SECONDS)

    fun guideNeedsRefresh(state: EpgStateView?, nowEpochSeconds: Long): Boolean =
        isStale(state?.syncedAtEpochSeconds, nowEpochSeconds, GUIDE_MAX_AGE_SECONDS)

    /**
     * Vrai si jamais chargé, trop ancien, ou daté dans le futur (horloge de l'appareil qui a reculé) :
     * dans le doute, on recharge plutôt que de rester bloqué.
     */
    private fun isStale(syncedAt: Long?, now: Long, maxAgeSeconds: Long): Boolean {
        if (syncedAt == null || syncedAt > now) return true
        return now - syncedAt >= maxAgeSeconds
    }
}
