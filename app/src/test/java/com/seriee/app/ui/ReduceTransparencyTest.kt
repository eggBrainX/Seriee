package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Palette-level pins for "Reduce transparency" (#182): borders keep their
 * own alpha through the composite instead of turning solid white/black, and
 * the gradient / accentSoft translucency is flattened with the surfaces.
 */
class ReduceTransparencyTest {

    private fun reduced(style: AppThemeStyle, mode: AppThemeMode = AppThemeMode.Dark) =
        resolvePalette(mode = mode, style = style, reduceTransparency = true)

    @Test
    fun `frost dark border composites instead of turning solid white`() {
        val p = reduced(AppThemeStyle.Frost)

        assertEquals(Color(0x29FFFFFF).compositeOver(p.bg), p.border)
        assertNotEquals(Color.White, p.border)
        assertEquals(1f, p.border.alpha)
    }

    @Test
    fun `liquid dark flattens surfaces border accentSoft and gradient`() {
        val glass = resolvePalette(mode = AppThemeMode.Dark, style = AppThemeStyle.Liquid)
        val p = reduced(AppThemeStyle.Liquid)

        assertTrue(glass.isGlass)
        assertTrue(glass.animatedGradient)
        assertFalse(p.isGlass)
        assertFalse(p.isLiquidGlass)
        assertFalse(p.animatedGradient)
        assertNull(p.gradient)
        assertTrue(p.reduceTransparency)

        assertEquals(Color(0x59FFFFFF).compositeOver(p.bg), p.border)
        assertNotEquals(Color.White, p.border)
        assertEquals(glass.accentSoft.compositeOver(p.bg), p.accentSoft)
        listOf(p.card, p.surface, p.elevated, p.chip, p.border, p.accentSoft).forEach {
            assertEquals(1f, it.alpha)
        }
    }

    @Test
    fun `liquid light drops its gradient too`() {
        val p = reduced(AppThemeStyle.Liquid, AppThemeMode.Light)

        assertNull(p.gradient)
        assertFalse(p.animatedGradient)
        assertEquals(1f, p.accentSoft.alpha)
        assertTrue(p.reduceTransparency)
    }

    @Test
    fun `custom light glass border does not turn solid near-black`() {
        val custom = CustomThemeColors(
            backgroundStart = Color(0xFFFFF7D6),
            glass = true
        )
        val glass = resolvePalette(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            custom = custom
        )
        val p = resolvePalette(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            custom = custom,
            reduceTransparency = true
        )

        assertEquals(glass.border.compositeOver(p.bg), p.border)
        assertNotEquals(Color(0xFF0F172A), p.border)
        assertEquals(1f, p.border.alpha)
        assertFalse(p.isGlass)
    }

    @Test
    fun `custom solid gradient is flattened even without glass`() {
        val custom = CustomThemeColors(
            backgroundStart = Color(0xFF101828),
            backgroundEnd = Color(0xFF7C2A64),
            gradient = true
        )
        val p = resolvePalette(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            custom = custom,
            reduceTransparency = true
        )

        assertNull(p.gradient)
        assertEquals(1f, p.accentSoft.alpha)
        assertEquals(1f, p.border.alpha)
        assertTrue(p.reduceTransparency)
    }

    @Test
    fun `classic accentSoft flattens and the flag is set`() {
        val normal = resolvePalette(mode = AppThemeMode.Dark, style = AppThemeStyle.Classic)
        val p = reduced(AppThemeStyle.Classic)

        assertFalse(normal.reduceTransparency)
        assertTrue(normal.accentSoft.alpha < 1f)
        assertEquals(normal.accentSoft.compositeOver(p.bg), p.accentSoft)
        assertEquals(1f, p.accentSoft.alpha)
        assertTrue(p.reduceTransparency)
    }

    @Test
    fun `cyber keeps its character and only loses the effects`() {
        val p = reduced(AppThemeStyle.Cyber)

        assertTrue(p.isCyber)
        assertFalse(p.cyberEffects)
        assertTrue(p.reduceTransparency)
        assertEquals(CyberColors.Void, p.bg)
    }
}
