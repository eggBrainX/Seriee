package com.seriee.app

import com.seriee.app.ui.RUBBER_BAND_FACTOR
import com.seriee.app.ui.rubberBandOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `rubberBandOffset`: the iOS rubber-band curve behind the Phase 3.2
 * overscroll (initial slope = RUBBER_BAND_FACTOR, asymptote =
 * RUBBER_BAND_FACTOR * limit, odd-symmetric).
 */
class MotionMathTest {

    private val limit = 1000f

    @Test
    fun `zero distance is zero`() {
        assertEquals(0f, rubberBandOffset(0f, limit), 0f)
        assertEquals(0f, rubberBandOffset(0f, 250f), 0f)
    }

    @Test
    fun `monotonically increasing`() {
        var previous = rubberBandOffset(0f, limit)
        var d = 10f
        while (d <= 5000f) {
            val current = rubberBandOffset(d, limit)
            assertTrue("offset($d)=$current must exceed previous $previous", current > previous)
            previous = current
            d += 10f
        }
    }

    @Test
    fun `bounded above by factor times limit`() {
        val asymptote = RUBBER_BAND_FACTOR * limit
        // Never reaches the asymptote, even for absurd pulls...
        assertTrue(rubberBandOffset(1_000_000f, limit) < asymptote)
        assertTrue(rubberBandOffset(50_000f, limit) < asymptote)
        // ...but gets arbitrarily close to it.
        assertTrue(rubberBandOffset(1_000_000f, limit) > asymptote * 0.99f)
    }

    @Test
    fun `symmetric for negative distances`() {
        for (d in listOf(1f, 40f, 250f, 999f, 4000f)) {
            assertEquals(
                rubberBandOffset(d, limit),
                -rubberBandOffset(-d, limit),
                0.001f
            )
        }
        assertTrue(rubberBandOffset(-250f, limit) < 0f)
        assertTrue(rubberBandOffset(-1_000_000f, limit) > -RUBBER_BAND_FACTOR * limit)
    }

    @Test
    fun `small distances keep roughly the factor slope`() {
        // For d << limit the curve is nearly linear with slope = factor.
        val offset = rubberBandOffset(2f, 1_000_000f)
        assertEquals(RUBBER_BAND_FACTOR * 2f, offset, 0.01f)
    }

    @Test
    fun `non-positive limit yields zero`() {
        assertEquals(0f, rubberBandOffset(100f, 0f), 0f)
        assertEquals(0f, rubberBandOffset(100f, -10f), 0f)
    }
}
