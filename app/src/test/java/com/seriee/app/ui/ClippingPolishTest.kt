package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Label font cap for large font scales (#386). */
class ClippingPolishTest {

    @Test
    fun labelScaleUnchangedUpToCap() {
        assertEquals(1f, cappedLabelScale(0.85f), 0.001f)
        assertEquals(1f, cappedLabelScale(1f), 0.001f)
        assertEquals(1f, cappedLabelScale(1.3f), 0.001f)
    }

    @Test
    fun labelScaleCapsEffectiveSizePastCap() {
        // Font 2.0: effective size stays at the 1.6x rendering (hunt10 M10).
        assertEquals(0.8f, cappedLabelScale(2f), 0.001f)
        assertEquals(1.6f, 2f * cappedLabelScale(2f), 0.001f)
        assertEquals(1.6f, 1.6f * cappedLabelScale(1.6f), 0.001f)
    }
}
