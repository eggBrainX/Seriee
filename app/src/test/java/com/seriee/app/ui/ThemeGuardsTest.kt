package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.ThemePresetCodec
import com.seriee.app.data.clampThemeAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric for org.json (extras round-trip) and android.graphics.Color.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemeGuardsTest {

    // ------------------------------------------------------------- #326 hex

    @Test
    fun `eight digit hex is ARGB not RGB`() {
        // 80FF0000 = translucent red; the old field read RGB 80FF00 (green).
        val parsed = parseHexColorInput("80FF0000", currentAlpha = 1f)
        assertEquals(Color(0x80FF0000), parsed)
    }

    @Test
    fun `six digit hex is RGB keeping current alpha`() {
        val parsed = parseHexColorInput("FF0000", currentAlpha = 0.5f)
        assertEquals(0xFF0000, parsed!!.toArgb() and 0xFFFFFF)
        assertEquals(0.5f, parsed.alpha, 0.01f)
    }

    @Test
    fun `partial hex does not parse`() {
        assertNull(parseHexColorInput("FF00", 1f))
        assertNull(parseHexColorInput("FF00000", 1f))
        assertNull(parseHexColorInput("", 1f))
    }

    // ---------------------------------------------------------- #326 alpha

    @Test
    fun `clampThemeAlpha raises only below the floor`() {
        assertEquals(0xFF112233L, clampThemeAlpha(0x00112233L, 0xFF))
        assertEquals(0x80112233L, clampThemeAlpha(0x10112233L, 0x80))
        assertEquals(0xC0112233L, clampThemeAlpha(0xC0112233L, 0x80))
        assertEquals(0x00112233L, clampThemeAlpha(0x00112233L, 0))
    }

    @Test
    fun `theme code clamps invisible accent background and text to opaque`() {
        val preset = ThemePresetCodec.decode(
            "seriee-theme:1;style=Custom;accent=00FF0000;bg1=0000FF00;" +
                "bg2=100000FF;t_text=00112233;t_muted=20445566;" +
                "t_card=10778899;t_surface=00AABBCC;t_border=10DDEEFF"
        )!!
        assertEquals(0xFFFF0000L, preset.accent)
        assertEquals(0xFF00FF00L, preset.backgroundStart)
        assertEquals(0xFF0000FFL, preset.backgroundEnd)
        assertEquals(0xFF112233L, preset.extras.text)
        assertEquals(0xFF445566L, preset.extras.muted)
        // Surfaces keep deliberate translucency down to the 50% floor.
        assertEquals(0x80778899L, preset.extras.card)
        assertEquals(0x80AABBCCL, preset.extras.surface)
        // Borders are exempt: a faint hairline is legitimate.
        assertEquals(0x10DDEEFFL, preset.extras.border)
    }

    @Test
    fun `palette resolution clamps alpha from any source`() {
        val palette = resolvePalette(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            custom = CustomThemeColors(
                accent = Color(0x00FF0000),
                backgroundStart = Color(0x0000FF00),
                backgroundEnd = Color(0x100000FF),
                gradient = true,
                extras = CustomThemeExtras(
                    text = 0x00112233L,
                    card = 0x10778899L
                )
            )
        )
        assertEquals(1f, palette.accent.alpha, 0.001f)
        assertEquals(1f, palette.bg.alpha, 0.001f)
        assertTrue(palette.gradient!!.all { it.alpha >= 0.999f })
        assertEquals(1f, palette.text.alpha, 0.001f)
        assertEquals(0.5f, palette.card.alpha, 0.01f)
    }

    @Test
    fun `restored extras json clamps alpha too`() {
        val extras = CustomThemeExtras.fromJson(
            """{"text":${0x00112233L},"card":${0x10778899L}}"""
        )
        assertEquals(0xFF112233L, extras.text)
        assertEquals(0x80778899L, extras.card)
    }

    // ---------------------------------------------------------- #327 swatch

    @Test
    fun `material you swatch halves use their own scheme`() {
        assertEquals(
            "light",
            materialYouSchemeForMode(AppThemeMode.Light, true, "light", "dark")
        )
        assertEquals(
            "dark",
            materialYouSchemeForMode(AppThemeMode.Dark, false, "light", "dark")
        )
        assertEquals(
            "light",
            materialYouSchemeForMode(AppThemeMode.System, false, "light", "dark")
        )
        assertEquals(
            "dark",
            materialYouSchemeForMode(AppThemeMode.System, true, "light", "dark")
        )
        assertNull(materialYouSchemeForMode<String>(AppThemeMode.System, true, null, null))
    }

    @Test
    fun `neo preview palette primary is the selected tone`() {
        NeoBrutalistColors.setTone(NeoTone.Pink)
        try {
            val palette = previewPalette(
                AppThemeMode.Light, AppThemeStyle.NeoBrutalism, systemDark = false
            )
            assertEquals(NeoTone.Pink.color, palette.primary)
        } finally {
            NeoBrutalistColors.setTone(NeoTone.Yellow)
        }
    }
}
