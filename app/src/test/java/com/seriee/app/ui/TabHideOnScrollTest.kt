package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabHideOnScrollTest {

    private fun controller(enabled: Boolean = true) = TabHideController(
        enabled = enabled,
        hideThresholdPx = 100f,
        showThresholdPx = 50f
    )

    @Test
    fun `hides after accumulated downward scroll passes threshold`() {
        val c = controller()
        c.onScrollDelta(-60f)
        assertTrue(c.visible)
        c.onScrollDelta(-60f)
        assertFalse(c.visible)
    }

    @Test
    fun `scrolling back up past smaller threshold shows again`() {
        val c = controller()
        c.onScrollDelta(-150f)
        assertFalse(c.visible)
        c.onScrollDelta(30f)
        assertFalse(c.visible)
        c.onScrollDelta(30f)
        assertTrue(c.visible)
    }

    @Test
    fun `direction change resets accumulator so jitter never hides`() {
        val c = controller()
        repeat(10) {
            c.onScrollDelta(-40f)
            c.onScrollDelta(40f)
        }
        assertTrue(c.visible)
    }

    @Test
    fun `idle timeout shows the bar after two seconds`() {
        assertEquals(2_000L, TabHideController.IDLE_SHOW_DELAY_MS)
        val c = controller()
        c.onScrollDelta(-150f)
        assertFalse(c.visible)
        c.onIdleTimeout()
        assertTrue(c.visible)
    }

    @Test
    fun `reaching top and tab switch show the bar`() {
        val c = controller()
        c.onScrollDelta(-150f)
        c.onReachedTop()
        assertTrue(c.visible)
        c.onScrollDelta(-150f)
        c.onTabSwitch()
        assertTrue(c.visible)
    }

    @Test
    fun `disabled never hides and disabling shows immediately`() {
        val off = controller(enabled = false)
        off.onScrollDelta(-500f)
        assertTrue(off.visible)

        val c = controller()
        c.onScrollDelta(-150f)
        assertFalse(c.visible)
        c.setEnabled(false)
        assertTrue(c.visible)
        c.onScrollDelta(-500f)
        assertTrue(c.visible)
    }

    @Test
    fun `fling deltas hide and reveal like user scroll`() {
        // #516: fling (SideEffect) used to be ignored entirely.
        val c = controller()
        c.onFlingDelta(-150f)
        assertFalse(c.visible)
        c.onFlingDelta(60f)
        assertTrue(c.visible)
    }

    @Test
    fun `enabling starts from a visible bar`() {
        val c = controller(enabled = false)
        c.setEnabled(true)
        assertTrue(c.visible)
        c.onScrollDelta(-150f)
        assertFalse(c.visible)
        c.setEnabled(false)
        assertTrue(c.visible)
        c.setEnabled(true)
        assertTrue(c.visible)
    }

    @Test
    fun `zero delta is ignored`() {
        val c = controller()
        c.onScrollDelta(0f)
        assertTrue(c.visible)
    }
}
