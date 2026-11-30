package com.seriee.app

/** Pure policy for the biometric app lock's background re-lock rule. */
object AppLockPolicy {
    const val RELOCK_AFTER_MS = 30_000L

    /**
     * True when the app was backgrounded for longer than the re-lock window.
     * [backgroundedAt] is an `elapsedRealtime` timestamp; 0 means not backgrounded.
     */
    fun shouldRelock(backgroundedAt: Long, now: Long): Boolean =
        backgroundedAt > 0L && now - backgroundedAt > RELOCK_AFTER_MS
}
