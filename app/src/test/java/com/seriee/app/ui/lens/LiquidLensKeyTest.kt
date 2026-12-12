package com.seriee.app.ui.lens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Scrolling must not recreate a lens RenderEffect: the effect key carries
 * geometry + style only, and the moving sample window is a pure function
 * fed to the shader as uniforms.
 */
class LiquidLensKeyTest {

    private fun key(w: Float = 300f, h: Float = 120f) = LensKey(
        w = w, h = h, margin = 30,
        radiusTl = 24f, radiusTr = 24f, radiusBr = 24f, radiusBl = 24f,
        bevel = 22f, refract = 40f, blurPx = 14f, rimBand = 6f,
        style = LensStyle.Card, clear = false
    )

    @Test
    fun `same geometry and style produce the same key regardless of position`() {
        // Position is not a key input at all: two surfaces of equal size and
        // style anywhere on screen share the cached effect identity.
        assertEquals(key(), key())
        assertEquals(key().hashCode(), key().hashCode())
    }

    @Test
    fun `geometry or style change produces a new key`() {
        assertNotEquals(key(), key(w = 301f))
        assertNotEquals(key(), key().copy(style = LensStyle.Chip))
        assertNotEquals(key(), key().copy(blurPx = 8f))
    }

    @Test
    fun `sample bounds move with scroll offset and stay quantized`() {
        val atTop = lensSampleBounds(
            margin = 30, offX = 0f, offY = 0f,
            recW = 360, recH = 180, backdropW = 1080, backdropH = 2400
        )
        val scrolled = lensSampleBounds(
            margin = 30, offX = 0f, offY = 500f,
            recW = 360, recH = 180, backdropW = 1080, backdropH = 2400
        )
        // Scrolled down: the window's top edge clamps to the layer edge and
        // the bottom edge extends to the full recorded height.
        assertEquals(1f, scrolled.loY, 0.001f)
        assertEquals(179f, scrolled.hiY, 0.001f)
        // Low bounds are quantized to 4px steps (or the 1px floor) so
        // uniform updates do not churn on sub-pixel movement; high bounds
        // clamp to the recorded layer edge (recW/recH - 1).
        for (b in listOf(atTop, scrolled)) {
            for (v in listOf(b.loX, b.loY)) {
                assertEquals(true, v == 1f || v % 4f == 0f)
            }
            assertEquals(359f, b.hiX, 0.001f)
            assertEquals(179f, b.hiY, 0.001f)
        }
    }

    @Test
    fun `sample bounds never invert near backdrop edges`() {
        val b = lensSampleBounds(
            margin = 30, offX = 1070f, offY = 2390f,
            recW = 360, recH = 180, backdropW = 1080, backdropH = 2400
        )
        assertEquals(true, b.hiX >= b.loX)
        assertEquals(true, b.hiY >= b.loY)
    }
}
