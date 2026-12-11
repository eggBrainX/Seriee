package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Unit tests for the Library year RangeSlider value clamping (#111). */
class YearRangeClampTest {

    private val bounds = 1990 to 2024

    @Test
    fun unboundedSentinelsResolveToFullBounds() {
        val range = clampedYearRange(0f, 0f, bounds)
        assertEquals(1990f, range.start, 0f)
        assertEquals(2024f, range.endInclusive, 0f)
    }

    @Test
    fun valueInsideBoundsPassesThroughUnchanged() {
        val range = clampedYearRange(2000f, 2010f, bounds)
        assertEquals(2000f, range.start, 0f)
        assertEquals(2010f, range.endInclusive, 0f)
    }

    @Test
    fun startBelowBoundsMinIsClampedUp() {
        val range = clampedYearRange(1980f, 2010f, bounds)
        assertEquals(1990f, range.start, 0f)
        assertEquals(2010f, range.endInclusive, 0f)
    }

    @Test
    fun endAboveBoundsMaxIsClampedDown() {
        val range = clampedYearRange(2000f, 2030f, bounds)
        assertEquals(2000f, range.start, 0f)
        assertEquals(2024f, range.endInclusive, 0f)
    }

    @Test
    fun rangeFullyBelowShrunkBoundsCollapsesToBoundsMin() {
        // Stored 2000..2005, library now spans only 2018..2024.
        val range = clampedYearRange(2000f, 2005f, 2018 to 2024)
        assertEquals(2018f, range.start, 0f)
        assertEquals(2018f, range.endInclusive, 0f)
    }

    @Test
    fun rangeFullyAboveShrunkBoundsCollapsesToBoundsMax() {
        // Stored 2020..2024, library now spans only 1990..2015.
        val range = clampedYearRange(2020f, 2024f, 1990 to 2015)
        assertEquals(2015f, range.start, 0f)
        assertEquals(2015f, range.endInclusive, 0f)
    }

    @Test
    fun oneSidedSentinelLeavesTheOtherSideClamped() {
        val range = clampedYearRange(1980f, 0f, bounds)
        assertEquals(1990f, range.start, 0f)
        assertEquals(2024f, range.endInclusive, 0f)
    }

    @Test
    fun yearFilterLabelIsNullWhenUnbounded() {
        assertNull(yearFilterLabel(0f, 0f))
    }

    @Test
    fun yearFilterLabelFormatsBothSides() {
        assertEquals("2010 – 2015", yearFilterLabel(2010f, 2015f))
    }

    @Test
    fun yearFilterLabelFormatsOneSidedSentinels() {
        assertEquals("2010 –", yearFilterLabel(2010f, 0f))
        assertEquals("– 2015", yearFilterLabel(0f, 2015f))
    }

    @Test
    fun equalBoundsAreSafe() {
        val range = clampedYearRange(2000f, 2010f, 2015 to 2015)
        assertEquals(2015f, range.start, 0f)
        assertEquals(2015f, range.endInclusive, 0f)
    }
}
