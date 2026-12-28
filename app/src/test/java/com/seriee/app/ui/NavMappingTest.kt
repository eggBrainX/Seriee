package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Issue #601: five nav slots (Add in the center) over four pager pages. */
class NavMappingTest {

    @Test
    fun pagesMapToSlotsSkippingAdd() {
        assertEquals(0, NavMapping.slotForPage(NavMapping.PAGE_PROGRESS))
        assertEquals(1, NavMapping.slotForPage(NavMapping.PAGE_LIBRARY))
        assertEquals(3, NavMapping.slotForPage(NavMapping.PAGE_INSIGHTS))
        assertEquals(4, NavMapping.slotForPage(NavMapping.PAGE_DISCOVER))
    }

    @Test
    fun slotsMapBackToPagesAndAddIsAnAction() {
        assertEquals(NavMapping.PAGE_PROGRESS, NavMapping.pageForSlot(0))
        assertEquals(NavMapping.PAGE_LIBRARY, NavMapping.pageForSlot(1))
        assertNull(NavMapping.pageForSlot(NavMapping.SLOT_ADD))
        assertEquals(NavMapping.PAGE_INSIGHTS, NavMapping.pageForSlot(3))
        assertEquals(NavMapping.PAGE_DISCOVER, NavMapping.pageForSlot(4))
        assertNull(NavMapping.pageForSlot(5))
        assertNull(NavMapping.pageForSlot(-1))
    }

    @Test
    fun slotForPageClampsOutOfRangePages() {
        assertEquals(0, NavMapping.slotForPage(-3))
        assertEquals(4, NavMapping.slotForPage(99))
    }

    @Test
    fun indicatorPositionCrossesTheAddSlot() {
        assertEquals(0f, NavMapping.slotPosition(0f), 0.001f)
        assertEquals(1f, NavMapping.slotPosition(1f), 0.001f)
        // Halfway Library -> Insights the pill is over the Add slot.
        assertEquals(2f, NavMapping.slotPosition(1.5f), 0.001f)
        assertEquals(3f, NavMapping.slotPosition(2f), 0.001f)
        assertEquals(4f, NavMapping.slotPosition(3f), 0.001f)
        assertEquals(0f, NavMapping.slotPosition(-1f), 0.001f)
        assertEquals(4f, NavMapping.slotPosition(9f), 0.001f)
    }

    @Test
    fun talkBackNextPreviousClampAtTheEnds() {
        assertEquals(1, NavMapping.nextPage(0))
        assertEquals(2, NavMapping.nextPage(1))
        assertEquals(3, NavMapping.nextPage(3))
        assertEquals(0, NavMapping.previousPage(0))
        assertEquals(1, NavMapping.previousPage(2))
    }
}
