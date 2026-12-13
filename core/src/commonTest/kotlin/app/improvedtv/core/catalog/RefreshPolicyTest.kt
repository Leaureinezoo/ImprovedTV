package app.improvedtv.core.catalog

import app.improvedtv.core.epg.EpgStateView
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

    private fun guide(syncedAt: Long?) = EpgStateView(1, syncedAt, 10)

    @Test fun guideNeverSyncedNeedsRefresh() = assertTrue(RefreshPolicy.guideNeedsRefresh(null, now))
    @Test fun guideTwentyThreeHoursIsFresh() = assertFalse(RefreshPolicy.guideNeedsRefresh(guide(now - 23 * 3600), now))
    @Test fun guideTwentyFiveHoursIsStale() = assertTrue(RefreshPolicy.guideNeedsRefresh(guide(now - 25 * 3600), now))
    @Test fun guideFutureTimestampNeedsRefresh() = assertTrue(RefreshPolicy.guideNeedsRefresh(guide(now + 3600), now))
}
