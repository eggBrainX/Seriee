package com.seriee.app.data

/**
 * Pure freshness/backoff decisions for background refreshes, kept separate
 * from the ViewModel so the boundaries are unit-testable.
 */
object RefreshPolicy {

    /**
     * How long a Discover mode's results stay fresh. Trending/seasonal
     * lists move slowly, but without a TTL a long-lived process served
     * days-old (or last season's) results until pull-to-refresh.
     */
    const val DISCOVER_TTL_MS = 6L * 60 * 60 * 1000

    /** Minimum gap between airing-refresh attempts, urgent or not. */
    const val AIRING_MIN_INTERVAL_MS = 60L * 60 * 1000

    /** Gap after which a routine (nothing overdue) airing refresh runs again. */
    const val AIRING_ROUTINE_INTERVAL_MS = 6L * 60 * 60 * 1000

    /** True when a Discover cache loaded at [loadedAt] may still be served. */
    fun isDiscoverCacheFresh(loadedAt: Long, now: Long): Boolean =
        loadedAt > 0L && now - loadedAt in 0 until DISCOVER_TTL_MS

    /** Minimum gap before a failed Discover mode auto-retries. */
    const val DISCOVER_FAILURE_BACKOFF_MS = 5L * 60 * 1000

    /**
     * True while a Discover mode that failed at [failedAt] must not
     * auto-retry (issue #289): switching modes back and forth used to
     * re-hit the network every time. An explicit pull-to-refresh
     * (force) always bypasses this.
     */
    fun isDiscoverFailureBackedOff(failedAt: Long, now: Long): Boolean =
        failedAt > 0L && now - failedAt in 0 until DISCOVER_FAILURE_BACKOFF_MS

    /**
     * Backoff honouring the server's Retry-After (hunt10 M9): the
     * longer of the fixed backoff and the requested delay wins.
     */
    fun discoverRetryUntil(failedAt: Long, retryAfterMs: Long?): Long =
        failedAt + maxOf(DISCOVER_FAILURE_BACKOFF_MS, retryAfterMs ?: 0L)

    fun isDiscoverRetryBlocked(retryUntil: Long, now: Long): Boolean =
        retryUntil > now

    /**
     * Whether an airing-refresh pass may run. AniList and TVmaze are
     * rate-limited, so reopening the app must not re-hit them every time:
     * attempts are at least [AIRING_MIN_INTERVAL_MS] apart, routine passes
     * at most every [AIRING_ROUTINE_INTERVAL_MS], while an overdue or
     * never-checked title ([urgent]) only waits out the minimum interval.
     * A last attempt in the future (clock moved backwards) never blocks
     * forever: it counts as due once the routine interval has passed in
     * absolute terms, and urgent titles are never blocked by it.
     */
    /** Retry delay after an airing refresh that produced no updates. */
    const val AIRING_FAILURE_RETRY_MS = 15L * 60 * 1000

    /**
     * The `lastAiringRefreshAt` value to persist after a refresh that
     * produced no updates (offline / source failure): backdated so the
     * next attempt is allowed after [AIRING_FAILURE_RETRY_MS] instead of
     * the full minimum interval a successful pass earns (issue #287).
     * Stamping `now` before the fetch used to make failures consume the
     * whole backoff.
     */
    fun airingFailureStamp(now: Long): Long =
        now - (AIRING_MIN_INTERVAL_MS - AIRING_FAILURE_RETRY_MS)

    fun shouldRefreshAiring(now: Long, lastAttemptAt: Long, urgent: Boolean): Boolean {
        if (lastAttemptAt <= 0L) return true
        val elapsed = now - lastAttemptAt
        if (elapsed < 0L) return urgent
        if (elapsed < AIRING_MIN_INTERVAL_MS) return false
        return urgent || elapsed >= AIRING_ROUTINE_INTERVAL_MS
    }
}
