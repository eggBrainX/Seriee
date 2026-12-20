package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.ThemePreset
import com.seriee.app.data.ThemePresetCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomThemePaletteTest {

    private val accent = Color(0xFFFFDE59)
    private val darkBackground = Color(0xFF101828)
    private val lightBackground = Color(0xFFFFF7D6)

    private fun palette(custom: CustomThemeColors, reduceTransparency: Boolean = false) =
        resolvePalette(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            custom = custom,
            reduceTransparency = reduceTransparency
        )

    @Test
    fun `solid custom uses chosen background as the base`() {
        val p = palette(CustomThemeColors(accent = accent, backgroundStart = darkBackground))

        assertEquals(darkBackground, p.bg)
        assertFalse(p.isLight)
        assertNull(p.gradient)
        assertFalse(p.isGlass)
        assertFalse(p.isNeoBrutalist)
    }

    @Test
    fun `light background flips text and surfaces to light`() {
        val p = palette(CustomThemeColors(accent = accent, backgroundStart = lightBackground))

        assertTrue(p.isLight)
        assertTrue(p.text.luminance() < 0.5f)
        assertTrue(p.card.luminance() > p.bg.luminance())
    }

    @Test
    fun `gradient exposes both stops`() {
        val end = Color(0xFF7C2A64)
        val p = palette(
            CustomThemeColors(
                accent = accent,
                backgroundStart = darkBackground,
                backgroundEnd = end,
                gradient = true
            )
        )

        assertEquals(listOf(darkBackground, end), p.gradient)
    }

    @Test
    fun `glass surfaces are translucent until transparency is reduced`() {
        val glass = palette(CustomThemeColors(accent = accent, backgroundStart = darkBackground, glass = true))
        assertTrue(glass.isGlass)
        assertTrue(glass.isLiquidGlass)
        assertTrue(glass.card.alpha < 1f)
        assertTrue(glass.surface.alpha < 1f)

        val opaque = palette(
            CustomThemeColors(accent = accent, backgroundStart = darkBackground, glass = true),
            reduceTransparency = true
        )
        assertFalse(opaque.isGlass)
        assertEquals(1f, opaque.card.alpha)
        assertEquals(1f, opaque.surface.alpha)
    }

    @Test
    fun `high contrast adopts neo brutalist tokens but keeps the accent`() {
        val p = palette(
            CustomThemeColors(
                accent = accent,
                backgroundStart = lightBackground,
                highContrast = true
            )
        )

        assertTrue(p.isNeoBrutalist)
        assertTrue(p.isLight)
        assertEquals(lightBackground, p.bg)
        assertEquals(accent, p.primary)
        assertEquals(accent, p.accent)
        assertEquals(Color.Black, p.text)
    }

    @Test
    fun `theme code round-trips glass and high contrast`() {
        val preset = ThemePreset(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            gradient = true,
            glass = true,
            highContrast = false
        )
        val decoded = ThemePresetCodec.decode(ThemePresetCodec.encode(preset))

        assertEquals(preset, decoded)
    }

    @Test
    fun `preview palette honours reduce transparency`() {
        val glass = previewPalette(AppThemeMode.Dark, AppThemeStyle.Liquid, systemDark = true)
        val flat = previewPalette(
            AppThemeMode.Dark, AppThemeStyle.Liquid,
            systemDark = true, reduceTransparency = true
        )

        assertTrue(glass.isGlass)
        assertFalse(flat.isGlass)
        assertFalse(flat.isLiquidGlass)
        assertEquals(1f, flat.card.alpha, 0.001f)
    }

    @Test
    fun `cyber preview follows the previewed mode`() {
        val dark = previewPalette(AppThemeMode.Dark, AppThemeStyle.Cyber, systemDark = true)
        val light = previewPalette(AppThemeMode.Light, AppThemeStyle.Cyber, systemDark = false)

        assertFalse(dark.isLight)
        assertTrue(light.isLight)
        assertEquals(CyberColors.Void, dark.bg)
        assertEquals(CyberColors.PaperBg, light.bg)
        // Light accent is the ink-darkened neon, not the raw neon.
        assertTrue(light.accent.luminance() < dark.accent.luminance())
    }

    @Test
    fun `older theme codes default the new fields to off`() {
        val legacy = "seriee-theme:1;mode=Dark;style=Custom;accent=FFFFDE59;bg1=FF101828;bg2=FF7C2A64;gradient=1;flat=0"
        val decoded = ThemePresetCodec.decode(legacy)

        assertFalse(decoded!!.glass)
        assertFalse(decoded.highContrast)
    }

    @Test
    fun `popup container keeps an alpha floor over a custom background image`() {
        // Worst case from #184: Custom glass + image at minimum surface
        // opacity drops elevated to ~0.31 alpha; popups float over
        // arbitrary content with no blur/dim, so their container must not.
        // hasImage verifies the file decodes, so the fixture must be real.
        val image = java.io.File.createTempFile("seriee-bg", ".jpg")
        image.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()))
        try {
            val p = palette(
                CustomThemeColors(
                    accent = accent,
                    backgroundStart = darkBackground,
                    glass = true,
                    extras = CustomThemeExtras(
                        imagePath = image.absolutePath,
                        imageEnabled = true,
                        surfaceOpacity = 0.25f
                    )
                )
            )
            assertTrue(p.elevated.alpha < 0.35f)
            assertEquals(1f, p.popupContainerColor().alpha, 0.01f)
        } finally {
            image.delete()
        }
    }

    @Test
    fun `custom background photo applies to every theme style`() {
        val image = java.io.File.createTempFile("seriee-bg", ".jpg")
        image.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()))
        try {
            val extras = CustomThemeExtras(
                imagePath = image.absolutePath,
                imageEnabled = true,
                imageDim = 0.4f,
                surfaceOpacity = 0.5f
            )
            for (style in AppThemeStyle.entries) {
                val p = resolvePalette(
                    AppThemeMode.Dark, style,
                    custom = CustomThemeColors(extras = extras)
                )
                assertTrue("$style should carry the backdrop", p.hasBackdropPhoto)
                assertTrue("$style dim floor", p.backdropDim >= 0.4f)
            }
            // Reduce transparency still hides the photo everywhere.
            val flat = resolvePalette(
                AppThemeMode.Dark, AppThemeStyle.Metro,
                custom = CustomThemeColors(extras = extras),
                reduceTransparency = true
            )
            assertFalse(flat.hasBackdropPhoto)
        } finally {
            image.delete()
        }
    }

    @Test
    fun `popup container is opaque for built-in glass and unchanged elsewhere`() {
        for (style in listOf(AppThemeStyle.Frost, AppThemeStyle.Liquid)) {
            val p = resolvePalette(AppThemeMode.Dark, style)
            assertTrue(p.isGlass)
            assertEquals(1f, p.popupContainerColor().alpha, 0.01f)
        }
        // Non-glass styles keep their solid surface exactly.
        val classic = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Classic)
        assertEquals(classic.surface, classic.popupContainerColor())
        val neo = resolvePalette(AppThemeMode.Dark, AppThemeStyle.NeoBrutalism)
        assertEquals(neo.surface, neo.popupContainerColor())
    }

    @Test
    fun `reduce transparency popup container stays the flattened surface`() {
        val p = palette(
            CustomThemeColors(accent = accent, backgroundStart = darkBackground, glass = true),
            reduceTransparency = true
        )
        assertFalse(p.isGlass)
        assertEquals(p.surface, p.popupContainerColor())
        assertEquals(1f, p.popupContainerColor().alpha, 0.01f)
    }
}
