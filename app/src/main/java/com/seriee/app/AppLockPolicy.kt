package com.seriee.app

/** Pure policy for the biometric app lock's background re-lock rule. */
object AppLockPolicy {
    const val RELOCK_AFTER_MS = 30_000L

    /**
     * True when the app was backgrounded for longer than the re-lock window.
     * [backgroundedAt] is an `elapsedRealtime` timestamp; 0 means not backgrounded.
     * [timeoutMs] is the user-chosen window; the default keeps the
     * historical 30-second rule.
     */
    fun shouldRelock(backgroundedAt: Long, now: Long, timeoutMs: Long = RELOCK_AFTER_MS): Boolean =
        backgroundedAt > 0L && now - backgroundedAt > timeoutMs
}
