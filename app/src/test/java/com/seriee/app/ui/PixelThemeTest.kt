package com.seriee.app.ui

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Typography
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.ThemePreset
import com.seriee.app.data.ThemePresetCodec
import com.seriee.app.data.WatchStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelThemeTest {

    @After
    fun reset() {
        PixelState.active = false
        MetroState.active = false
        PixelColors.setAccent(PixelAccent.Pink)
    }

    private val box = Size(200f, 200f)
    private val density = Density(1f)

    private fun corners(shape: androidx.compose.ui.graphics.Shape): List<Float> {
        val s = shape as CornerBasedShape
        return listOf(
            s.topStart.toPx(box, density),
            s.topEnd.toPx(box, density),
            s.bottomEnd.toPx(box, density),
            s.bottomStart.toPx(box, density)
        )
    }

    @Test
    fun `dark palette is a deep indigo night with cream type`() {
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Pixel)

        assertTrue(p.isPixel)
        assertFalse(p.isLight)
        assertEquals(Color(0xFF1A1033), p.bg)
        assertEquals(Color(0xFF2B1D52), p.card)
        assertEquals(Color(0xFFFFF4D6), p.text)
        // Flat and definite: no glass, no gradient, a fully opaque outline.
        assertFalse(p.isGlass)
        assertFalse(p.isNeoBrutalist)
        assertFalse(p.isMetro)
        assertTrue(p.border.alpha > 0.99f)
        // The soft accent is a solid blend, never a translucent wash.
        assertEquals(1f, p.accentSoft.alpha, 0.001f)
    }

    @Test
    fun `light palette is parchment with dark plum outlines`() {
        val p = resolvePalette(AppThemeMode.Light, AppThemeStyle.Pixel)

        assertTrue(p.isPixel)
        assertTrue(p.isLight)
        assertEquals(Color(0xFFFFF1D0), p.bg)
        assertEquals(Color(0xFF2A1A4A), p.text)
        assertEquals(Color(0xFF2A1A4A), p.border)
        assertEquals(1f, p.accentSoft.alpha, 0.001f)
    }

    @Test
    fun `accent and primary follow the chosen colour`() {
        PixelColors.setAccent(PixelAccent.Lime)
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Pixel)

        assertEquals(PixelAccent.Lime.color, p.accent)
        assertEquals(PixelAccent.Lime.color, p.primary)
    }

    @Test
    fun `there are eight accents and unknown names fall back to pink`() {
        assertEquals(8, PixelAccent.entries.size)
        assertEquals(PixelAccent.Pink, PixelAccent.fromName("nope"))
        assertEquals(PixelAccent.Pink, PixelAccent.fromName(null))
        assertEquals(PixelAccent.Pink, PixelAccent.fromName("Pink"))
        assertEquals(PixelAccent.Blue, PixelAccent.fromName("Blue"))
    }

    @Test
    fun `every accent carries readable text on its fill`() {
        PixelAccent.entries.forEach { accent ->
            PixelColors.setAccent(accent)
            val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Pixel)
            assertTrue(
                "${accent.name} text on accent fill",
                contrastRatio(p.accent, p.onAccent) >= 4.5f
            )
        }
    }

    @Test
    fun `body and muted text clear WCAG AA on the main surfaces`() {
        val dark = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Pixel)
        listOf(dark.bg, dark.card, dark.surface, dark.elevated, dark.chip).forEach { surface ->
            assertTrue(contrastRatio(dark.text, surface) >= 7f)
            assertTrue(contrastRatio(dark.muted, surface) >= 4.5f)
        }
        val light = resolvePalette(AppThemeMode.Light, AppThemeStyle.Pixel)
        listOf(light.bg, light.card, light.surface, light.elevated, light.chip).forEach { surface ->
            assertTrue(contrastRatio(light.text, surface) >= 7f)
            assertTrue(contrastRatio(light.muted, surface) >= 4.5f)
        }
    }

    @Test
    fun `rounded shapes are cut squares only while pixel is active`() {
        PixelState.active = false
        val round = RoundedCornerShape(22.dp)
        assertFalse(round is CutCornerShape)
        assertEquals(listOf(22f, 22f, 22f, 22f), corners(round))

        PixelState.active = true
        val cut = RoundedCornerShape(22.dp)
        assertTrue(cut is CutCornerShape)
        assertEquals(listOf(22f, 22f, 22f, 22f), corners(cut))
        // Circles become stair-stepped pixel blobs.
        assertTrue(CircleShape is PixelShape)

        // Metro keeps priority if both flags were ever set.
        MetroState.active = true
        assertEquals(listOf(0f, 0f, 0f, 0f), corners(RoundedCornerShape(22.dp)))
    }

    @Test
    fun `pixel shape steps are two cells wide and clamp on tiny shapes`() {
        // createOutline builds an android.graphics.Path, which plain JVM
        // tests cannot touch — so the step math it runs on is tested here.
        assertEquals(4f, pixelStepPx(4.dp, Size(96f, 96f), density), 0.001f)
        assertEquals(2f, pixelStepPx(2.dp, Size(96f, 96f), density), 0.001f)
        // A 6 px box cannot fit a 4 px step twice: the step clamps to 6/4,
        // then rounds to a whole pixel.
        assertEquals(2f, pixelStepPx(4.dp, Size(6f, 6f), density), 0.001f)
        assertTrue(PixelShape(4.dp) is androidx.compose.ui.graphics.Shape)
    }

    @Test
    fun `typography pairs press start display with pixelify body`() {
        assertEquals(PixelDisplayFont, PixelTypography.titleLarge.fontFamily)
        assertEquals(PixelDisplayFont, PixelTypography.labelSmall.fontFamily)
        assertEquals(PixelBodyFont, PixelTypography.bodyLarge.fontFamily)
        assertEquals(PixelBodyFont, PixelTypography.bodySmall.fontFamily)
        // Display text shrinks: Press Start 2P is far wider than a normal face.
        assertTrue(PixelTypography.titleLarge.fontSize < Typography().titleLarge.fontSize)
    }

    @Test
    fun `material scheme follows the palette, not the default purple`() {
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Pixel)
        val scheme = pixelColorScheme(p)

        assertEquals(p.accent, scheme.primary)
        assertEquals(p.bg, scheme.background)
        assertEquals(Color.Transparent, scheme.surfaceTint)
        assertEquals(p.danger, scheme.error)
    }

    @Test
    fun `status colours are fixed and colourful`() {
        assertEquals(Color(0xFF4DB8FF), pixelStatusColor(WatchStatus.Watching, isLight = false))
        assertEquals(Color(0xFF2563EB), pixelStatusColor(WatchStatus.Watching, isLight = true))
        assertEquals(Color(0xFF5CFF8F), pixelStatusColor(WatchStatus.Completed, isLight = false))
        assertEquals(Color(0xFFFFD93D), pixelStatusColor(WatchStatus.PlanToWatch, isLight = false))
        assertEquals(Color(0xFF9B5CFF), pixelStatusColor(WatchStatus.ComingSoon, isLight = true))
        assertEquals(Color(0xFFE5383B), pixelStatusColor(WatchStatus.Dropped, isLight = true))
    }

    @Test
    fun `step easing moves in six hard steps`() {
        assertEquals(0f, pixelStepEasing.transform(0f), 0.001f)
        assertEquals(0.5f, pixelStepEasing.transform(0.5f), 0.001f)
        assertEquals(5f / 6f, pixelStepEasing.transform(0.99f), 0.001f)
        assertEquals(1f, pixelStepEasing.transform(1f), 0.001f)
    }

    @Test
    fun `theme code round-trips the pixel accent and old codes default to pink`() {
        val code = ThemePresetCodec.encode(
            ThemePreset(style = AppThemeStyle.Pixel, pixelAccent = "Lime")
        )
        val decoded = ThemePresetCodec.decode(code)!!
        assertEquals(AppThemeStyle.Pixel, decoded.style)
        assertEquals("Lime", decoded.pixelAccent)

        val legacy = "seriee-theme:1;mode=Dark;style=Classic;accent=FFFFDE59;bg1=FF101828;bg2=FF7C2A64;gradient=1;flat=0"
        assertEquals("Pink", ThemePresetCodec.decode(legacy)!!.pixelAccent)
    }

    @Test
    fun `pixel is an enum style placed before custom`() {
        val styles = AppThemeStyle.entries
        assertTrue(styles.indexOf(AppThemeStyle.Pixel) < styles.indexOf(AppThemeStyle.Custom))
        assertEquals(AppThemeStyle.Pixel, AppThemeStyle.fromName("Pixel"))
        assertEquals(AppThemeStyle.Custom, styles.last())
    }
}
