package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RefreshRateTest {
    @Test fun empty_returns_null() { assertNull(selectRefreshRate(emptyList())) }
    @Test fun sixty_only_returns_null() { assertNull(selectRefreshRate(listOf(60f))) }
    @Test fun picks_120() { assertEquals(120f, selectRefreshRate(listOf(60f, 90f, 120f))!!, 0f) }
    @Test fun picks_smallest_at_or_above_target() { assertEquals(120f, selectRefreshRate(listOf(144f, 120f, 60f))!!, 0f) }
    @Test fun ignores_non_positive() { assertNull(selectRefreshRate(listOf(0f, -5f, 60f))) }
    @Test fun custom_target() { assertEquals(90f, selectRefreshRate(listOf(60f, 90f, 120f), 90f)!!, 0f) }
    @Test fun hz144_only_returns_144_when_target_120() { assertEquals(144f, selectRefreshRate(listOf(144f), 120f)!!, 0f) }

    @Test fun mode_selects_same_resolution_smallest_at_or_above_target() {
        val modes = listOf(
            RefreshRateMode(1, 1080, 2400, 60f),
            RefreshRateMode(2, 1080, 2400, 120f),
            RefreshRateMode(3, 720, 1600, 120f),
        )
        val chosen = selectRefreshRateMode(modes, 1080, 2400, 120f)
        assertEquals(2, chosen?.modeId)
    }

    @Test fun mode_ignores_different_resolution() {
        val modes = listOf(
            RefreshRateMode(1, 1080, 2400, 60f),
            RefreshRateMode(2, 720, 1600, 120f),
        )
        assertNull(selectRefreshRateMode(modes, 1080, 2400, 120f))
    }
}
