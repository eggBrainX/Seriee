package com.seriee.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabAutoHideTest {

    private fun controller() = TabAutoHideController(collapseThresholdPx = 100f)

    @Test
    fun `collapses only after the downward threshold accumulates`() {
        val c = controller()
        var collapsed = false
        collapsed = c.onScroll(-40f, collapsed, enabled = true)
        assertFalse(collapsed)
        collapsed = c.onScroll(-40f, collapsed, enabled = true)
        assertFalse(collapsed)
        collapsed = c.onScroll(-40f, collapsed, enabled = true)
        assertTrue(collapsed)
    }

    @Test
    fun `expands after a smaller upward threshold while collapsed`() {
        val c = controller()
        var collapsed = c.onScroll(-150f, false, enabled = true)
        assertTrue(collapsed)
        collapsed = c.onScroll(30f, collapsed, enabled = true)
        assertTrue(collapsed)
        collapsed = c.onScroll(30f, collapsed, enabled = true)
        assertFalse(collapsed)
    }

    @Test
    fun `direction change resets accumulation so jitter never flaps`() {
        val c = controller()
        var collapsed = false
        repeat(5) {
            collapsed = c.onScroll(-90f, collapsed, enabled = true)
            collapsed = c.onScroll(10f, collapsed, enabled = true)
        }
        assertFalse(collapsed)
    }

    @Test
    fun `disabled always expands and accrues no travel`() {
        val c = controller()
        assertFalse(c.onScroll(-500f, true, enabled = false))
        // Re-enabling afterwards starts from zero travel.
        assertFalse(c.onScroll(-50f, false, enabled = true))
    }

    @Test
    fun `explicit expand resets accumulated travel`() {
        val c = controller()
        var collapsed = c.onScroll(-90f, false, enabled = true)
        collapsed = c.expand()
        assertFalse(collapsed)
        assertFalse(c.onScroll(-90f, collapsed, enabled = true))
    }

    @Test
    fun `zero delta keeps the current state`() {
        val c = controller()
        assertTrue(c.onScroll(0f, true, enabled = true))
        assertFalse(c.onScroll(0f, false, enabled = true))
    }
}
