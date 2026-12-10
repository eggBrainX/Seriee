package com.seriee.app.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the inset math behind issue #189: the floating chrome clears
 * whichever is taller, the status bar or the punch-hole cutout, and the
 * page inset reserves exactly the banner slot's height (plus its gaps)
 * while a banner is showing — nothing when it is not.
 */
class CutoutBannerInsetsTest {

    @Test
    fun `cutout taller than the status bar wins`() {
        // Status bar hidden (inset 0) on a punch-hole device: the cutout
        // is the floor the top bar must clear.
        assertEquals(28.dp, cutoutAwareTop(statusBar = 0.dp, cutout = 28.dp))
        assertEquals(32.dp, cutoutAwareTop(statusBar = 24.dp, cutout = 32.dp))
    }

    @Test
    fun `status bar taller than the cutout wins`() {
        assertEquals(24.dp, cutoutAwareTop(statusBar = 24.dp, cutout = 20.dp))
        assertEquals(24.dp, cutoutAwareTop(statusBar = 24.dp, cutout = 0.dp))
        assertEquals(0.dp, cutoutAwareTop(statusBar = 0.dp, cutout = 0.dp))
    }

    @Test
    fun `no banner reserves nothing`() {
        assertEquals(0.dp, bannerReserveHeight(visible = false, measuredHeight = 64.dp))
        assertEquals(0.dp, bannerReserveHeight(visible = false, measuredHeight = 0.dp))
    }

    @Test
    fun `visible banner reserves its measured height plus gaps`() {
        // 2.dp under the top bar + banner + 8.dp above the first row.
        assertEquals(74.dp, bannerReserveHeight(visible = true, measuredHeight = 64.dp))
        assertEquals(90.dp, bannerReserveHeight(visible = true, measuredHeight = 80.dp))
    }

    @Test
    fun `visible but unmeasured banner reserves the estimate`() {
        assertEquals(74.dp, bannerReserveHeight(visible = true, measuredHeight = 0.dp))
    }
}
