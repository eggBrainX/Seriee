package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The share-card accent picker works on raw pixels and stays deterministic. */
class ShareAccentTest {

    private fun argb(r: Int, g: Int, b: Int, a: Int = 0xFF): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun redOf(c: Int) = (c shr 16) and 0xFF
    private fun greenOf(c: Int) = (c shr 8) and 0xFF
    private fun blueOf(c: Int) = c and 0xFF

    @Test
    fun emptyInputFallsBack() {
        assertEquals(SHARE_ACCENT_FALLBACK, dominantAccentColor(IntArray(0)))
    }

    @Test
    fun greyPosterFallsBack() {
        val greys = IntArray(64) { argb(120, 120, 120) }
        assertEquals(SHARE_ACCENT_FALLBACK, dominantAccentColor(greys))
    }

    @Test
    fun nearWhitePosterFallsBack() {
        val whites = IntArray(64) { argb(250, 250, 250) }
        assertEquals(SHARE_ACCENT_FALLBACK, dominantAccentColor(whites))
    }

    @Test
    fun transparentPixelsAreIgnored() {
        val ghost = IntArray(64) { argb(220, 30, 30, a = 0) }
        assertEquals(SHARE_ACCENT_FALLBACK, dominantAccentColor(ghost))
    }

    @Test
    fun bluePosterYieldsBlueAccent() {
        val blues = IntArray(64) { argb(34, 85, 204) }
        val accent = dominantAccentColor(blues)
        assertNotEquals(SHARE_ACCENT_FALLBACK, accent)
        assertTrue(blueOf(accent) > redOf(accent))
        assertTrue(blueOf(accent) > greenOf(accent))
    }

    @Test
    fun redPosterYieldsRedAccent() {
        val reds = IntArray(64) { argb(204, 40, 44) }
        val accent = dominantAccentColor(reds)
        assertTrue(redOf(accent) > greenOf(accent))
        assertTrue(redOf(accent) > blueOf(accent))
    }

    @Test
    fun mixedPosterStillPicksAColour() {
        val mixed = IntArray(64) { i -> if (i % 2 == 0) argb(30, 160, 90) else argb(25, 25, 30) }
        val accent = dominantAccentColor(mixed)
        assertNotEquals(SHARE_ACCENT_FALLBACK, accent)
        assertTrue(greenOf(accent) > redOf(accent))
    }
}
