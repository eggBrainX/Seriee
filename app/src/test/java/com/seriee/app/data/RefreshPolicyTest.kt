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
        // Clock moved backwards: urgent is not blocked, routine waits.
        assertTrue(RefreshPolicy.shouldRefreshAiring(now, now + 3_600_000, urgent = true))
        assertFalse(RefreshPolicy.shouldRefreshAiring(now, now + 3_600_000, urgent = false))
    }
}
