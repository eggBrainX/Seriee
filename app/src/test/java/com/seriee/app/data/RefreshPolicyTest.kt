package com.seriee.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Freshness/backoff boundaries behind issue #198's background fixes. */
class RefreshPolicyTest {

    private val now = 1_800_000_000_000L

    @Test
    fun `discover cache is fresh only inside the ttl`() {
        assertFalse(RefreshPolicy.isDiscoverCacheFresh(0L, now))
        assertTrue(RefreshPolicy.isDiscoverCacheFresh(now, now))
        assertTrue(
            RefreshPolicy.isDiscoverCacheFresh(now - RefreshPolicy.DISCOVER_TTL_MS + 1, now)
        )
        assertFalse(
            RefreshPolicy.isDiscoverCacheFresh(now - RefreshPolicy.DISCOVER_TTL_MS, now)
        )
        assertFalse(RefreshPolicy.isDiscoverCacheFresh(now + 60_000, now))
    }

    @Test
    fun `discover failure backs off auto retry`() {
        assertFalse(RefreshPolicy.isDiscoverFailureBackedOff(0L, now))
        assertTrue(RefreshPolicy.isDiscoverFailureBackedOff(now, now))
        assertTrue(
            RefreshPolicy.isDiscoverFailureBackedOff(
                now - RefreshPolicy.DISCOVER_FAILURE_BACKOFF_MS + 1, now
            )
        )
        assertFalse(
            RefreshPolicy.isDiscoverFailureBackedOff(
                now - RefreshPolicy.DISCOVER_FAILURE_BACKOFF_MS, now
            )
        )
    }

    @Test
    fun `airing refresh backs off across app opens`() {
        // Never attempted: always runs.
        assertTrue(RefreshPolicy.shouldRefreshAiring(now, 0L, urgent = false))
        // Inside the minimum interval: never runs, even when urgent.
        assertFalse(
            RefreshPolicy.shouldRefreshAiring(
                now, now - RefreshPolicy.AIRING_MIN_INTERVAL_MS + 1, urgent = true
            )
        )
        // Past the minimum but inside the routine interval: urgent only.
        val mid = now - RefreshPolicy.AIRING_MIN_INTERVAL_MS
        assertTrue(RefreshPolicy.shouldRefreshAiring(now, mid, urgent = true))
        assertFalse(RefreshPolicy.shouldRefreshAiring(now, mid, urgent = false))
        // Past the routine interval: routine passes run again.
        assertTrue(
            RefreshPolicy.shouldRefreshAiring(
                now, now - RefreshPolicy.AIRING_ROUTINE_INTERVAL_MS, urgent = false
            )
        )
        // A failed/empty pass stamps a backdated value: retry is allowed
        // after the failure delay, not the full minimum interval (#287).
        val failureStamp = RefreshPolicy.airingFailureStamp(now)
        assertFalse(
            RefreshPolicy.shouldRefreshAiring(
                now + RefreshPolicy.AIRING_FAILURE_RETRY_MS - 1, failureStamp, urgent = true
            )
        )
        assertTrue(
            RefreshPolicy.shouldRefreshAiring(
                now + RefreshPolicy.AIRING_FAILURE_RETRY_MS, failureStamp, urgent = true
            )
        )
        // Clock moved backwards: urgent is not blocked, routine waits.
        assertTrue(RefreshPolicy.shouldRefreshAiring(now, now + 3_600_000, urgent = true))
        assertFalse(RefreshPolicy.shouldRefreshAiring(now, now + 3_600_000, urgent = false))
    }
}
