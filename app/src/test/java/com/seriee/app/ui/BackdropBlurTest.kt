package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one-time backdrop pre-blur: stronger blur computes on a smaller
 * copy, and the separable box blur actually mixes neighbouring pixels
 * (with edge clamping, so a uniform image stays uniform).
 */
class BackdropBlurTest {

    @Test
    fun `no blur keeps the decoded size`() {
        assertEquals(2048, backdropBlurEdge(2048, 0f))
        assertEquals(2048, backdropBlurEdge(2048, 0.5f))
        assertEquals(0, backdropBlurRadius(0f))
    }

    @Test
    fun `stronger blur computes on a smaller copy`() {
        val mild = backdropBlurEdge(2048, 5f)
        val strong = backdropBlurEdge(2048, 25f)
        assertTrue(mild < 2048)
        assertTrue(strong < mild)
        // Never collapses to nothing, even for a tiny source.
        assertTrue(backdropBlurEdge(64, 25f) >= 32)
        assertTrue(backdropBlurRadius(25f) > backdropBlurRadius(5f))
    }

    @Test
    fun `box blur leaves a uniform image uniform`() {
        val pixels = IntArray(9) { 0xFF336699.toInt() }
        val blurred = boxBlurPixels(pixels, 3, 3, radius = 1, passes = 2)
        assertTrue(blurred.all { it == 0xFF336699.toInt() })
    }

    @Test
    fun `box blur mixes a bright centre into its neighbours`() {
        val pixels = IntArray(9) { 0xFF000000.toInt() }
        pixels[4] = 0xFFFFFFFF.toInt()
        val blurred = boxBlurPixels(pixels, 3, 3, radius = 1, passes = 1)
        // Centre dims, corners brighten, alpha stays opaque everywhere.
        assertTrue((blurred[4] and 0xFF) < 0xFF)
        assertTrue((blurred[0] and 0xFF) > 0)
        assertTrue(blurred.all { (it ushr 24) == 0xFF })
    }

    @Test
    fun `zero radius is a copy, not the same array`() {
        val pixels = intArrayOf(1, 2, 3, 4)
        val blurred = boxBlurPixels(pixels, 2, 2, radius = 0, passes = 2)
        assertEquals(pixels.toList(), blurred.toList())
        assertTrue(pixels !== blurred)
    }
}
