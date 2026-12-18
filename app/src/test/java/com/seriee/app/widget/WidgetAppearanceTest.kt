package com.seriee.app.widget

import androidx.compose.ui.graphics.toArgb
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.ui.CyberAccent
import com.seriee.app.ui.CyberColors
import com.seriee.app.ui.MetroAccent
import com.seriee.app.ui.MetroColors
import com.seriee.app.ui.NeoBrutalistColors
import com.seriee.app.ui.NeoTone
import com.seriee.app.ui.effectiveThemeStyle
import com.seriee.app.ui.resolvePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #325/#328/#329: widgets resolve the same effective style as the app
 * (battery-saver AMOLED scope), and widget surface shapes follow
 * Metro/Cyber/Neo instead of always being rounded.
 */
class WidgetAppearanceTest {

    @Test
    fun `battery saver AMOLED only replaces Classic in dark mode`() {
        assertEquals(
            AppThemeStyle.Amoled,
            effectiveThemeStyle(AppThemeStyle.Classic, dark = true, batterySaverAmoled = true, powerSave = true)
        )
        // Inert everywhere else: light mode, other styles, setting off, saver off.
        assertEquals(
            AppThemeStyle.Classic,
            effectiveThemeStyle(AppThemeStyle.Classic, dark = false, batterySaverAmoled = true, powerSave = true)
        )
        for (style in AppThemeStyle.entries - AppThemeStyle.Classic) {
            assertEquals(style, effectiveThemeStyle(style, dark = true, batterySaverAmoled = true, powerSave = true))
        }
        assertEquals(
            AppThemeStyle.Classic,
            effectiveThemeStyle(AppThemeStyle.Classic, dark = true, batterySaverAmoled = false, powerSave = true)
        )
        assertEquals(
            AppThemeStyle.Classic,
            effectiveThemeStyle(AppThemeStyle.Classic, dark = true, batterySaverAmoled = true, powerSave = false)
        )
    }

    private fun palette(style: AppThemeStyle, dark: Boolean = true) = resolvePalette(
        mode = if (dark) AppThemeMode.Dark else AppThemeMode.Light,
        style = style,
    )

    @Test
    fun `metro widget surfaces are square with no outline or shadow`() {
        val style = widgetSurfaceStyle(palette(AppThemeStyle.Metro), WidgetSurfaceKind.Root, density = 2f)
        assertEquals(0f, style.radiusPx, 0f)
        assertEquals(0f, style.chamferPx, 0f)
        assertEquals(0f, style.borderPx, 0f)
        assertNull(style.shadow)
    }

    @Test
    fun `cyber widget surfaces are chamfered, not rounded`() {
        val root = widgetSurfaceStyle(palette(AppThemeStyle.Cyber), WidgetSurfaceKind.Root, density = 1f)
        assertEquals(0f, root.radiusPx, 0f)
        // 55% of the 16dp corner, clamped to 14dp like the app chamfer.
        assertEquals(8.8f, root.chamferPx, 0.001f)
        assertTrue(root.borderPx > 0f)
        val button = widgetSurfaceStyle(palette(AppThemeStyle.Cyber), WidgetSurfaceKind.Button, density = 1f)
        assertTrue(button.chamferPx >= 3f)
        assertTrue(button.borderPx > 0f)
    }

    @Test
    fun `neo dark widget shadow uses the cream border, not black`() {
        val dark = palette(AppThemeStyle.NeoBrutalism, dark = true)
        val style = widgetSurfaceStyle(dark, WidgetSurfaceKind.Card, density = 1f)
        assertEquals(dark.border.toArgb(), style.shadow)
        assertTrue(style.shadowOffsetPx > 0f)
        assertTrue(style.borderPx >= 2f)

        val light = palette(AppThemeStyle.NeoBrutalism, dark = false)
        val lightStyle = widgetSurfaceStyle(light, WidgetSurfaceKind.Card, density = 1f)
        assertEquals(light.border.toArgb(), lightStyle.shadow)
    }

    @Test
    fun `stored accents reach the widget palette in a cold process`() {
        // Hunt5: loadWidgetPalette never seeded the accent singletons, so
        // a reboot/periodic widget update used the default Cyan/Cyan/
        // Yellow until the app was opened. Simulate the cold defaults,
        // then apply the stored picks exactly as loadWidgetPalette does.
        try {
            MetroColors.setAccent(MetroAccent.Cyan)
            CyberColors.setAccent(CyberAccent.Cyan)
            NeoBrutalistColors.setTone(NeoTone.Yellow)
            applyStoredWidgetAccents(
                metroAccentName = MetroAccent.Magenta.name,
                cyberAccentName = CyberAccent.Matrix.name,
                neoToneName = NeoTone.Pink.name,
            )
            assertEquals(MetroAccent.Magenta.color, palette(AppThemeStyle.Metro).primary)
            assertEquals(CyberAccent.Matrix.color, palette(AppThemeStyle.Cyber).primary)
            assertEquals(NeoTone.Pink.color, palette(AppThemeStyle.NeoBrutalism, dark = false).primary)
            // Unknown/missing names fall back to the defaults, never crash.
            applyStoredWidgetAccents(null, "nope", "")
            assertEquals(MetroAccent.Cyan.color, palette(AppThemeStyle.Metro).primary)
        } finally {
            MetroColors.setAccent(MetroAccent.Cyan)
            CyberColors.setAccent(CyberAccent.Cyan)
            NeoBrutalistColors.setTone(NeoTone.Yellow)
        }
    }

    @Test
    fun `classic widget surfaces keep the rounded treatment`() {
        val root = widgetSurfaceStyle(palette(AppThemeStyle.Classic), WidgetSurfaceKind.Root, density = 1f)
        assertEquals(16f, root.radiusPx, 0f)
        assertEquals(0f, root.chamferPx, 0f)
        assertNull(root.shadow)
    }
}
