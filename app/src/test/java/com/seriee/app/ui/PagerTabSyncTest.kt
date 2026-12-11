package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagerTabSyncTest {

    @Test
    fun `swipe without a tap target follows the pager page`() {
        val (tab, target) = pagerTabOnPageChanged(tapTargetPage = null, currentPage = 2)
        assertEquals(2, tab)
        assertNull(target)
    }

    @Test
    fun `tap target pins the tab while passing an intermediate page`() {
        // Far tap to Discover (4) teleports beside the target first:
        // currentPage reports 3, but the tab must stay on the target so
        // tab-gated UI does not flash for the intermediate page.
        val (tab, target) = pagerTabOnPageChanged(tapTargetPage = 4, currentPage = 3)
        assertEquals(4, tab)
        assertEquals(4, target)
    }

    @Test
    fun `reaching the tap target clears it`() {
        val (tab, target) = pagerTabOnPageChanged(tapTargetPage = 4, currentPage = 4)
        assertEquals(4, tab)
        assertNull(target)
    }

    @Test
    fun `scroll stop after a normal tap arrival keeps the tab on the target`() {
        val (tab, target) = pagerTabOnScrollStopped(settledPage = 4)
        assertEquals(4, tab)
        assertNull(target)
    }

    @Test
    fun `interrupted tap resyncs the tab to the settled page on scroll stop`() {
        // Regression (#161): tap Insights (2) from Progress (0), grab the
        // pager mid-animation and settle back on Progress. While grabbed,
        // page changes keep the tab pinned to the abandoned target...
        var state = pagerTabOnPageChanged(tapTargetPage = 2, currentPage = 1)
        assertEquals(2, state.first)
        state = pagerTabOnPageChanged(tapTargetPage = state.second, currentPage = 0)
        assertEquals(2, state.first)
        // ...but once scrolling stops, the tab must match the visible page
        // (Progress), not the target — otherwise the FAB stays hidden.
        val (tab, target) = pagerTabOnScrollStopped(settledPage = 0)
        assertEquals(0, tab)
        assertNull(target)
    }

    @Test
    fun `interrupted far tap settling on a third page resyncs to that page`() {
        // Tap Discover (4) from Progress (0): teleport reports 3, the user
        // grabs the pager and settles on Calendar (3) instead.
        var state = pagerTabOnPageChanged(tapTargetPage = 4, currentPage = 3)
        assertEquals(4, state.first)
        val (tab, target) = pagerTabOnScrollStopped(settledPage = 3)
        assertEquals(3, tab)
        assertNull(target)
        // A later genuine swipe follows the pager again (no stale target).
        state = pagerTabOnPageChanged(tapTargetPage = target, currentPage = 2)
        assertEquals(2, state.first)
        assertNull(state.second)
    }
}
