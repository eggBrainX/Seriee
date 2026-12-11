package com.seriee.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the pure background re-lock rule. */
class AppLockPolicyTest {

    @Test
    fun neverRelocksWithoutBackgroundMarker() {
        assertFalse(AppLockPolicy.shouldRelock(0L, 1_000_000L))
    }

    @Test
    fun doesNotRelockExactlyAtWindowBoundary() {
        val backgroundedAt = 1_000L
        assertFalse(
            AppLockPolicy.shouldRelock(backgroundedAt, backgroundedAt + AppLockPolicy.RELOCK_AFTER_MS)
        )
    }

    @Test
    fun relocksAfterWindow() {
        val backgroundedAt = 1_000L
        assertTrue(
            AppLockPolicy.shouldRelock(backgroundedAt, backgroundedAt + AppLockPolicy.RELOCK_AFTER_MS + 1)
        )
    }

    @Test
    fun immediateTimeoutRelocksOnAnyResume() {
        val backgroundedAt = 1_000L
        assertTrue(AppLockPolicy.shouldRelock(backgroundedAt, backgroundedAt + 1, timeoutMs = 0L))
    }

    @Test
    fun customTimeoutUsesItsOwnWindow() {
        val backgroundedAt = 1_000L
        assertFalse(AppLockPolicy.shouldRelock(backgroundedAt, backgroundedAt + 59_000L, timeoutMs = 60_000L))
        assertTrue(AppLockPolicy.shouldRelock(backgroundedAt, backgroundedAt + 61_000L, timeoutMs = 60_000L))
    }
}
