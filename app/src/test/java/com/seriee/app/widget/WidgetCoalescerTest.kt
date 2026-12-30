package com.seriee.app.widget

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hunt4 H: widget fan-out coalescing and 3-row clipping at min height. */
class WidgetCoalescerTest {

    @Test
    fun `update coalescer merges ids arriving mid-pass`() {
        val c = WidgetUpdateCoalescer()
        assertArrayEquals(intArrayOf(1, 2), c.offer(intArrayOf(1, 2)))
        // Mid-pass offers merge instead of queueing full reloads.
        assertNull(c.offer(intArrayOf(2, 3)))
        assertNull(c.offer(intArrayOf(4)))
        assertArrayEquals(intArrayOf(2, 3, 4), c.drain())
        assertNull(c.drain())
        // Idle again: next offer runs immediately.
        assertArrayEquals(intArrayOf(9), c.offer(intArrayOf(9)))
        assertNull(c.drain())
    }

    @Test
    fun `fanout coalescer owes one follow-up for mid-pass changes`() {
        val c = WidgetFanoutCoalescer()
        assertTrue(c.request())
        assertFalse(c.request())
        assertFalse(c.request())
        // Follow-up pass runs; no new changes during it.
        assertTrue(c.finish())
        assertFalse(c.finish())
        // Idle again.
        assertTrue(c.request())
        assertFalse(c.finish())
    }

    @Test
    fun `rows fit height instead of clipping at minimum`() {
        // Tonight rows are 56dp under a 56dp header block.
        assertEquals(1, widgetRowsForHeight(110, rowDp = 56))
        assertEquals(2, widgetRowsForHeight(180, rowDp = 56))
        assertEquals(3, widgetRowsForHeight(240, rowDp = 56))
        // Airing/CatchUp rows are 52dp.
        assertEquals(1, widgetRowsForHeight(110, rowDp = 52))
        assertEquals(3, widgetRowsForHeight(230, rowDp = 52))
        // Unknown height keeps all rows; never zero.
        assertEquals(3, widgetRowsForHeight(0, rowDp = 56))
        assertEquals(1, widgetRowsForHeight(60, rowDp = 56))
    }

    @Test
    fun `update coalescer callbacks fire with their batch`() {
        // Hunt5 D-M1: goAsync finishes ride the batch carrying the ids.
        val c = WidgetUpdateCoalescer()
        val fired = mutableListOf<String>()
        assertArrayEquals(intArrayOf(1), c.offer(intArrayOf(1)) { fired += "first" })
        assertNull(c.offer(intArrayOf(2)) { fired += "merged" })
        val (next, callbacks) = c.nextBatch()
        assertArrayEquals(intArrayOf(2), next)
        callbacks.forEach { it() }
        assertEquals(listOf("first"), fired)
        val (done, lastCallbacks) = c.nextBatch()
        assertNull(done)
        lastCallbacks.forEach { it() }
        assertEquals(listOf("first", "merged"), fired)
    }

    @Test
    fun `fanout coalescer callbacks fire with their pass`() {
        val c = WidgetFanoutCoalescer()
        val fired = mutableListOf<String>()
        assertTrue(c.request { fired += "first" })
        assertFalse(c.request { fired += "merged" })
        val (again, callbacks) = c.finishBatch()
        assertTrue(again)
        callbacks.forEach { it() }
        assertEquals(listOf("first"), fired)
        val (done, lastCallbacks) = c.finishBatch()
        assertFalse(done)
        lastCallbacks.forEach { it() }
        assertEquals(listOf("first", "merged"), fired)
    }

    @Test
    fun `guard reports wait for trailing render`() {
        // Hunt5 D-L2: inside the window the caller learns when to
        // render trailing instead of dropping the update.
        val name = "test.TrailingProvider"
        // 30s window (hunt10 M1).
        assertEquals(0L, WidgetUpdateGuard.acquireOrWaitMs(name, nowMs = 200_000L))
        assertEquals(29_000L, WidgetUpdateGuard.acquireOrWaitMs(name, nowMs = 201_000L))
        WidgetUpdateGuard.noteRun(name, nowMs = 230_000L)
        assertEquals(30_000L, WidgetUpdateGuard.acquireOrWaitMs(name, nowMs = 230_000L))
        assertEquals(0L, WidgetUpdateGuard.acquireOrWaitMs(name, nowMs = 260_000L))
    }
}
