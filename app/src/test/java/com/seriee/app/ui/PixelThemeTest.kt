package com.seriee.app.ui

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.ThemePreset
import com.seriee.app.data.ThemePresetCodec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelThemeTest {

    @After
    fun reset() {
        PixelState.active = false
        PixelColors.setAccent(PixelAccent.Pink)
    }

    private fun topStartPx(shape: androidx.compose.ui.graphics.Shape): Float =
        (shape as CornerBasedShape).topStart.toPx(Size(200f, 200f), Density(1f))

    @Test
    fun `pixel palettes are night and light and reuse the neo rendering path`() {
        val dark = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Pixel)
        val light = resolvePalette(AppThemeMode.Light, AppThemeStyle.Pixel)

        assertTrue(dark.isPixel)
        assertTrue(light.isPixel)
        assertTrue(dark.isNeoBrutalist)
        assertFalse(dark.isMetro)
        assertFalse(dark.isLight)
        assertTrue(light.isLight)
        assertEquals(PixelColors.NightBg, dark.bg)
        assertEquals(PixelColors.Cream, light.bg)
        assertEquals(PixelColors.Ink, dark.border)
        assertEquals(PixelColors.Ink, light.border)
    }

    @Test
    fun `accent follows the chosen pixel accent`() {
        PixelColors.setAccent(PixelAccent.Purple)
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Pixel)

        assertEquals(PixelAccent.Purple.color, p.accent)
        assertEquals(PixelAccent.Purple.color, p.primary)
    }

    @Test
    fun `there are eight accents and unknown names fall back to pink`() {
        assertEquals(8, PixelAccent.entries.size)
        assertEquals(PixelAccent.Pink, PixelAccent.fromName("nope"))
        assertEquals(PixelAccent.Pink, PixelAccent.fromName(null))
        assertEquals(PixelAccent.Lime, PixelAccent.fromName("Lime"))
    }

    @Test
    fun `neo tokens turn into pixel tokens only while pixel is active`() {
        PixelState.active = false
        assertEquals(Color(0xFF000000), NeoBrutalistColors.Black)

        PixelState.active = true
        PixelColors.setAccent(PixelAccent.Cyan)
        assertEquals(PixelColors.Ink, NeoBrutalistColors.Black)
        assertEquals(PixelAccent.Cyan.color, NeoBrutalistColors.Yellow)
        // The secondary pop colour steps aside when the accent is already pink.
        PixelColors.setAccent(PixelAccent.Pink)
        assertEquals(PixelColors.Sky, NeoBrutalistColors.Secondary)
    }

    @Test
    fun `rounded shapes become stair steps only while pixel is active`() {
        PixelState.active = false
        assertFalse(RoundedCornerShape(12.dp) is PixelCornerShape)

        PixelState.active = true
        assertTrue(RoundedCornerShape(12.dp) is PixelCornerShape)
        assertEquals(12f, topStartPx(RoundedCornerShape(12.dp)))
        assertTrue(SerieeShape.card is PixelCornerShape)
        assertTrue(CircleShape is PixelCornerShape)
    }

    @Test
    fun `pixel accent survives a theme code round trip`() {
        val code = ThemePresetCodec.encode(
            ThemePreset(style = AppThemeStyle.Pixel, pixelAccent = "Lime")
        )

        val decoded = ThemePresetCodec.decode(code)!!

        assertEquals(AppThemeStyle.Pixel, decoded.style)
        assertEquals("Lime", decoded.pixelAccent)
    }

    @Test
    fun `older theme codes without a pixel accent default to pink`() {
        val legacy = "seriee-theme:1;mode=Dark;style=Classic;accent=FFFFDE59;bg1=FF101828;bg2=FF7C2A64;gradient=1;flat=0"

        assertEquals("Pink", ThemePresetCodec.decode(legacy)!!.pixelAccent)
    }
}
