package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Issue #462: drag edge auto-scroll direction (edge zones + short viewport). */
class DragReorderTest {

    @Test
    fun edgeZonesScrollAndMiddleDoesNot() {
        // Viewport 0..1000, 100px edge zones.
        assertEquals(-1, dragEdgeScrollDirection(50f, 0, 1000, 100f))
        assertEquals(1, dragEdgeScrollDirection(950f, 0, 1000, 100f))
        assertEquals(0, dragEdgeScrollDirection(500f, 0, 1000, 100f))
        assertEquals(0, dragEdgeScrollDirection(100f, 0, 1000, 100f))
        assertEquals(0, dragEdgeScrollDirection(900f, 0, 1000, 100f))
    }

    @Test
    fun shortViewportNeverAutoScrolls() {
        assertEquals(0, dragEdgeScrollDirection(10f, 0, 200, 100f))
        assertEquals(0, dragEdgeScrollDirection(10f, 0, 1000, 0f))
        // Non-zero viewport start (content padding) is honoured.
        assertEquals(-1, dragEdgeScrollDirection(120f, 80, 1080, 100f))
        assertEquals(0, dragEdgeScrollDirection(200f, 80, 1080, 100f))
    }
}
