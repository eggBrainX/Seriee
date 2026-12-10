package com.seriee.app.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #168: the daily refresh alarm is shared by the main widget and all
 * feature widgets, so it may only be cancelled when every provider reports
 * zero placed widgets. Counts are [main, feature...] as gathered by
 * [SerieeWidgetProvider.cancelRefreshIfNoWidgetsPlaced].
 */
class WidgetRefreshLifecycleTest {

    @Test
    fun `cancels only when no widget of any kind remains`() {
        assertTrue(SerieeWidgetProvider.shouldCancelRefresh(listOf(0)))
        assertTrue(SerieeWidgetProvider.shouldCancelRefresh(listOf(0, 0, 0, 0)))
        assertTrue(SerieeWidgetProvider.shouldCancelRefresh(emptyList()))
    }

    @Test
    fun `keeps alarm while a feature widget remains after main removal`() {
        // Main widget removed (0), Countdown/AiringToday still placed.
        assertFalse(SerieeWidgetProvider.shouldCancelRefresh(listOf(0, 1, 0, 2)))
    }

    @Test
    fun `keeps alarm while main widget remains after feature removal`() {
        assertFalse(SerieeWidgetProvider.shouldCancelRefresh(listOf(1, 0, 0, 0)))
    }

    @Test
    fun `keeps alarm while several kinds remain`() {
        assertFalse(SerieeWidgetProvider.shouldCancelRefresh(listOf(2, 1, 3)))
    }
}
