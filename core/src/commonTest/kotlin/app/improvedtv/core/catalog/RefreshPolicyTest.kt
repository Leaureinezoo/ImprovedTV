package app.improvedtv.core.catalog

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RefreshPolicyTest {
    private val now = 1_765_000_000L
    private fun state(syncedAt: Long?) = CatalogStateView(1, syncedAt, 10)

    @Test fun neverSyncedNeedsRefresh() = assertTrue(RefreshPolicy.catalogNeedsRefresh(null, now))
    @Test fun missingTimestampNeedsRefresh() = assertTrue(RefreshPolicy.catalogNeedsRefresh(state(null), now))
    @Test fun elevenHoursIsFresh() = assertFalse(RefreshPolicy.catalogNeedsRefresh(state(now - 11 * 3600), now))
    @Test fun thirteenHoursIsStale() = assertTrue(RefreshPolicy.catalogNeedsRefresh(state(now - 13 * 3600), now))
    @Test fun futureTimestampNeedsRefresh() = assertTrue(RefreshPolicy.catalogNeedsRefresh(state(now + 3600), now))
}
