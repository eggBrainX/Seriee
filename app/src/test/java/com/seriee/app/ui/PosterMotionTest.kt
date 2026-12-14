package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterMotionTest {

    @Test
    fun `starts at rest so opening the sheet never jumps`() {
        val frame = PosterMotion.frameAt(0f)
        assertEquals(1f, frame.scale, 0.0001f)
        assertEquals(0f, frame.translationXFraction, 0.0001f)
        assertEquals(0f, frame.translationYFraction, 0.0001f)
    }

    @Test
    fun `ends at max zoom and drift`() {
        val frame = PosterMotion.frameAt(1f)
        assertEquals(PosterMotion.MAX_SCALE, frame.scale, 0.0001f)
        assertEquals(PosterMotion.MAX_DRIFT_X, frame.translationXFraction, 0.0001f)
        assertEquals(-PosterMotion.MAX_DRIFT_Y, frame.translationYFraction, 0.0001f)
    }

    @Test
    fun `motion is subtle and monotonic`() {
        var previous = PosterMotion.frameAt(0f)
        for (step in 1..20) {
            val frame = PosterMotion.frameAt(step / 20f)
            assertTrue(frame.scale >= previous.scale)
            assertTrue(frame.scale <= PosterMotion.MAX_SCALE)
            assertTrue(frame.translationXFraction in 0f..PosterMotion.MAX_DRIFT_X)
            // Drift never outruns the zoom headroom: no edge gap.
            assertTrue(frame.translationXFraction <= (frame.scale - 1f) / 2f + 0.0001f)
            assertTrue(kotlin.math.abs(frame.translationYFraction) <= PosterMotion.MAX_DRIFT_Y)
            previous = frame
        }
    }

    @Test
    fun `progress is clamped`() {
        assertEquals(PosterMotion.frameAt(0f), PosterMotion.frameAt(-1f))
        assertEquals(PosterMotion.frameAt(1f), PosterMotion.frameAt(2f))
    }

    @Test
    fun `gating - toggle, reduce motion, background and preview all stop motion`() {
        assertTrue(PosterMotion.shouldAnimate(true, false, true, false))
        assertFalse(PosterMotion.shouldAnimate(false, false, true, false))
        // Reduce Motion always wins over the toggle.
        assertFalse(PosterMotion.shouldAnimate(true, true, true, false))
        assertFalse(PosterMotion.shouldAnimate(true, false, false, false))
        assertFalse(PosterMotion.shouldAnimate(true, false, true, true))
    }
}
