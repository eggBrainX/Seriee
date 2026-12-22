package com.seriee.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hunt round 8 (A2): a pending Replace confirmation / encrypted-check
 * prompt must not sit forever describing a file that may have changed.
 */
class Hunt8PendingRestoreTest {

    @Test
    fun `pending restore expires after the ttl`() {
        val created = 1_000_000L
        assertFalse(
            PendingRestorePolicy.isExpired(
                created, created + PendingRestorePolicy.TTL_MS - 1
            )
        )
        assertTrue(
            PendingRestorePolicy.isExpired(
                created, created + PendingRestorePolicy.TTL_MS
            )
        )
        // A clock moved far backwards also makes the stamp untrustworthy.
        assertTrue(
            PendingRestorePolicy.isExpired(
                created, created - PendingRestorePolicy.TTL_MS
            )
        )
    }

    @Test
    fun `fingerprint mismatch only when both sides are known`() {
        assertTrue(
            PendingRestorePolicy.fingerprintMatches(100L, 5L, 100L, 5L)
        )
        assertFalse(
            PendingRestorePolicy.fingerprintMatches(100L, 5L, 101L, 5L)
        )
        assertFalse(
            PendingRestorePolicy.fingerprintMatches(100L, 5L, 100L, 6L)
        )
        // Providers that do not report size/mtime cannot prove a change;
        // the TTL still bounds the confirmation.
        assertTrue(
            PendingRestorePolicy.fingerprintMatches(null, null, 101L, 6L)
        )
        assertTrue(
            PendingRestorePolicy.fingerprintMatches(100L, 5L, null, null)
        )
    }
}
