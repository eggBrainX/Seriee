package com.seriee.app.ui

import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the palette gate behind the StreakCard weekly-goal steppers'
 * Liquid glass treatment (issue #116): GoalStepButton routes its face
 * through Modifier.liquidGlass exactly when [SeriePalette.isLiquidGlass]
 * is set, and keeps the solid accent fill everywhere else. The composable
 * itself branches on this one flag, so these assertions are the contract
 * that decides which styles get glass steppers.
 */
class GoalStepperGlassTest {

    private fun palette(
        style: AppThemeStyle,
        mode: AppThemeMode,
        reduceTransparency: Boolean = false
    ) = resolvePalette(mode = mode, style = style, reduceTransparency = reduceTransparency)

    @Test
    fun `liquid style engages the glass steppers in dark and light`() {
        assertTrue(palette(AppThemeStyle.Liquid, AppThemeMode.Dark).isLiquidGlass)
        assertTrue(palette(AppThemeStyle.Liquid, AppThemeMode.Light).isLiquidGlass)
    }

    @Test
    fun `frost stays solid - glass but not liquid`() {
        val dark = palette(AppThemeStyle.Frost, AppThemeMode.Dark)
        assertTrue(dark.isGlass)
        assertFalse(dark.isLiquidGlass)
        assertFalse(palette(AppThemeStyle.Frost, AppThemeMode.Light).isLiquidGlass)
    }

    @Test
    fun `every other built-in style keeps the solid stepper fill`() {
        val solid = listOf(
            AppThemeStyle.Classic,
            AppThemeStyle.Amoled,
            AppThemeStyle.Metro,
            AppThemeStyle.NeoBrutalism,
            AppThemeStyle.Cyber,
            // No dynamic scheme in tests: Material You falls back to the
            // Classic palettes, which are solid.
            AppThemeStyle.MaterialYou
        )
        for (style in solid) {
            assertFalse("$style dark", palette(style, AppThemeMode.Dark).isLiquidGlass)
            assertFalse("$style light", palette(style, AppThemeMode.Light).isLiquidGlass)
        }
    }

    @Test
    fun `reduce transparency flattens liquid back to the solid fill`() {
        val p = palette(AppThemeStyle.Liquid, AppThemeMode.Dark, reduceTransparency = true)
        assertFalse(p.isGlass)
        assertFalse(p.isLiquidGlass)
    }
}
