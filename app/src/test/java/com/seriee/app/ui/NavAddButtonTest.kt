package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavAddButtonTest {

    @Test
    fun addTileIsLargerThanBarContent() {
        // Owner request: the center + tile reads bigger than the other
        // tab buttons, whose active pill fits the 52dp bar content.
        assertTrue(NAV_ADD_BUTTON_SIZE_DP > NAV_BAR_CONTENT_HEIGHT_DP)
    }

    @Test
    fun addTileProtrudesAboveBarTopEdge() {
        // 58dp tile raised 11dp in a 52dp content row with 5dp vertical
        // padding: 29 + 11 - (26 + 5) = 9dp above the bar container.
        assertEquals(9f, navAddButtonProtrusionDp(), 0.001f)
        assertTrue(navAddButtonProtrusionDp() > 0f)
    }

    @Test
    fun addTileBottomStaysInsideBar() {
        val bottomFromContentTop =
            NAV_BAR_CONTENT_HEIGHT_DP / 2f - NAV_ADD_BUTTON_RAISE_DP +
                NAV_ADD_BUTTON_SIZE_DP / 2f
        assertTrue(bottomFromContentTop <= NAV_BAR_CONTENT_HEIGHT_DP)
    }
}
