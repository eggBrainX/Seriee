package com.seriee.app.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #336: spoofed APPWIDGET_UPDATE bursts are coalesced per provider. */
class WidgetUpdateGuardTest {

    @Test
    fun `bursts within the interval are coalesced per provider`() {
        val name = "test.ProviderA"
        assertTrue(WidgetUpdateGuard.tryAcquire(name, nowMs = 100_000L))
        assertFalse(WidgetUpdateGuard.tryAcquire(name, nowMs = 101_000L))
        assertFalse(WidgetUpdateGuard.tryAcquire(name, nowMs = 129_999L))
        assertTrue(WidgetUpdateGuard.tryAcquire(name, nowMs = 130_000L))
        // A different provider has its own budget.
        assertTrue(WidgetUpdateGuard.tryAcquire("test.ProviderB", nowMs = 101_000L))
    }

    @Test
    fun `a backwards clock jump does not stall the trailing render`() {
        val name = "test.ProviderClock"
        assertTrue(WidgetUpdateGuard.tryAcquire(name, nowMs = 100_000L))
        // TIME_SET/NTP moves the wall clock back an hour: the wait must be
        // bounded by the interval, never hours.
        val wait = WidgetUpdateGuard.acquireOrWaitMs(name, nowMs = 100_000L - 3_600_000L)
        assertTrue("wait was $wait", wait <= 30_000L)
    }
}
