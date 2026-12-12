package com.seriee.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationGatingTest {

    @Test
    fun `settled pager animates only the current page`() {
        // Neighbour pages stay composed for swipe feel
        // (beyondViewportPageCount = 1) but their perpetual animations
        // and minute tickers rest until the page becomes visible.
        for (page in 0..4) {
            val active = pagerPageAnimationsActive(page, currentPage = 2, targetPage = 2)
            if (page == 2) assertTrue(active) else assertFalse("page $page", active)
        }
    }

    @Test
    fun `swipe animates both the leaving and entering page`() {
        assertTrue(pagerPageAnimationsActive(page = 1, currentPage = 1, targetPage = 2))
        assertTrue(pagerPageAnimationsActive(page = 2, currentPage = 1, targetPage = 2))
        assertFalse(pagerPageAnimationsActive(page = 3, currentPage = 1, targetPage = 2))
        assertFalse(pagerPageAnimationsActive(page = 0, currentPage = 1, targetPage = 2))
    }

    @Test
    fun `far tap animates the teleport neighbour and the target only`() {
        // goToTab teleports beside a far target, then springs the last
        // step: current = 3, target = 4. Pages 0-2 are not composed at
        // all (beyondViewportPageCount = 1) and must not animate.
        assertTrue(pagerPageAnimationsActive(page = 3, currentPage = 3, targetPage = 4))
        assertTrue(pagerPageAnimationsActive(page = 4, currentPage = 3, targetPage = 4))
        assertFalse(pagerPageAnimationsActive(page = 2, currentPage = 3, targetPage = 4))
    }
}
