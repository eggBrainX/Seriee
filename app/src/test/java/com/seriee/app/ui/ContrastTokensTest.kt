package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contrast pins for issues #180/#181.
 *
 * Standard applied: WCAG AA 4.5:1 for every text pairing (fill text,
 * foreground tokens, scheme dual-use tokens, Custom text/muted). The only
 * 3:1 allowance is the rating-star glyph, a large graphical object, pinned
 * in [StarRatingBar] via `accessibleForeground(..., minRatio = 3f)`.
 */
class ContrastTokensTest {

    @After
    fun resetAccents() {
        MetroColors.setAccent(MetroAccent.Cyan)
        CyberColors.setAccent(CyberAccent.Cyan)
        NeoBrutalistColors.setTone(NeoTone.Yellow)
    }

    private fun assertAa(label: String, foreground: Color, backgrounds: List<Color>) {
        backgrounds.forEach { background ->
            val ratio = contrastRatio(foreground, background)
            assertTrue("$label: $ratio < 4.5 (fg=$foreground bg=$background)", ratio >= 4.5f)
        }
    }

    private fun palettes(): List<Pair<String, SeriePalette>> {
        val result = mutableListOf<Pair<String, SeriePalette>>()
        for (style in AppThemeStyle.entries) {
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                result += "$style/$mode" to resolvePalette(mode, style)
            }
        }
        for (accent in MetroAccent.entries) {
            MetroColors.setAccent(accent)
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                result += "Metro/${accent.name}/$mode" to resolvePalette(mode, AppThemeStyle.Metro)
            }
        }
        MetroColors.setAccent(MetroAccent.Cyan)
        for (accent in CyberAccent.entries) {
            CyberColors.setAccent(accent)
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                result += "Cyber/${accent.name}/$mode" to resolvePalette(mode, AppThemeStyle.Cyber)
            }
        }
        CyberColors.setAccent(CyberAccent.Cyan)
        for (tone in NeoTone.entries) {
            NeoBrutalistColors.setTone(tone)
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                result += "Neo/${tone.name}/$mode" to resolvePalette(mode, AppThemeStyle.NeoBrutalism)
            }
        }
        NeoBrutalistColors.setTone(NeoTone.Yellow)
        return result
    }

    @Test
    fun `contrastOn picks by computed ratio on the reported fills`() {
        // Liquid Dark accent, Frost Dark accent, Classic Dark accent: white
        // managed 2.26 / 2.54 / 3.68; black must win now.
        assertTrue(contrastOn(Color(0xFF2FB9EC)) == Color.Black)
        assertTrue(contrastOn(Color(0xFF82A6CC)) == Color.Black)
        assertTrue(contrastOn(Color(0xFF3B82F6)) == Color.Black)
        // Every Metro accent fill carries AA text, bright fills included.
        MetroAccent.entries.forEach { accent ->
            assertAa("Metro ${accent.name} fill text", contrastOn(accent.color), listOf(accent.color))
        }
        // Cyber neon fills keep void-black text at AA.
        CyberAccent.entries.forEach { accent ->
            assertAa("Cyber ${accent.name} fill text", cyberContrastOn(accent.color), listOf(accent.color))
        }
    }

    @Test
    fun `onPrimary and onAccent are split and both AA on their fills`() {
        palettes().forEach { (label, p) ->
            assertAa("$label onPrimary", p.onPrimary, listOf(p.primary))
            assertAa("$label onAccent", p.onAccent, listOf(p.accent))
            assertAa(
                "$label gradient text",
                p.onPrimaryAccent,
                listOf(p.primaryGradientFill, p.accentGradientFill)
            )
        }
        // The reported Liquid divergence: white on primary, black on accent.
        val liquid = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Liquid)
        assertTrue(liquid.onPrimary == Color.White)
        assertTrue(liquid.onAccent == Color.Black)
    }

    @Test
    fun `foreground tokens clear AA on palette surfaces while fills stay bright`() {
        palettes().forEach { (label, p) ->
            val backgrounds = p.foregroundBackgrounds()
            assertAa("$label primaryForeground", p.primaryForeground, backgrounds)
            assertAa("$label accentForeground", p.accentForeground, backgrounds)
            assertAa("$label successForeground", p.successForeground, backgrounds)
            assertAa("$label warningForeground", p.warningForeground, backgrounds)
            assertAa("$label dangerForeground", p.dangerForeground, backgrounds)
            assertAa("$label infoForeground", p.infoForeground, backgrounds)
            assertAa("$label reminderForeground", p.reminderForeground, backgrounds)
            assertAa("$label starForeground", p.starForeground, backgrounds)
        }
        // Identity: Metro Yellow / Neo Yellow fills are untouched; only the
        // foreground variant darkens.
        MetroColors.setAccent(MetroAccent.Yellow)
        val metro = resolvePalette(AppThemeMode.Light, AppThemeStyle.Metro)
        assertTrue(metro.accent == MetroAccent.Yellow.color)
        assertTrue(metro.accentForeground != metro.accent)
        val neo = resolvePalette(AppThemeMode.Light, AppThemeStyle.NeoBrutalism)
        assertTrue(neo.primary == NeoTone.Yellow.color)
        assertTrue(neo.primaryForeground != neo.primary)
    }

    @Test
    fun `material scheme dual-use tokens and inverse primary clear AA`() {
        palettes().forEach { (label, p) ->
            val scheme = schemeFor(p)
            val surfaces = listOf(scheme.background, scheme.surface)
            assertAa("$label scheme primary", scheme.primary, surfaces)
            assertAa("$label scheme secondary", scheme.secondary, surfaces)
            assertAa("$label scheme tertiary", scheme.tertiary, surfaces)
            assertAa("$label scheme error", scheme.error, surfaces)
            assertAa("$label scheme onPrimary", scheme.onPrimary, listOf(scheme.primary))
            assertAa("$label scheme onSecondary", scheme.onSecondary, listOf(scheme.secondary))
            assertAa("$label scheme onTertiary", scheme.onTertiary, listOf(scheme.tertiary))
            assertAa("$label scheme onError", scheme.onError, listOf(scheme.error))
            assertAa(
                "$label scheme onPrimaryContainer",
                scheme.onPrimaryContainer,
                listOf(scheme.primaryContainer)
            )
            assertAa(
                "$label scheme inversePrimary",
                scheme.inversePrimary,
                listOf(scheme.inverseSurface)
            )
            assertAa(
                "$label scheme inverseOnSurface",
                scheme.inverseOnSurface,
                listOf(scheme.inverseSurface)
            )
        }
    }

    @Test
    fun `liquid light signal colours clear AA on the background`() {
        val p = resolvePalette(AppThemeMode.Light, AppThemeStyle.Liquid)
        listOf(p.success, p.warning, p.danger, p.info, p.reminder, p.star).forEach { signal ->
            assertAa("Liquid Light signal $signal", signal, listOf(p.bg))
        }
    }

    @Test
    fun `liquid dark muted and chip text clear AA on every gradient stop`() {
        // Hunt5: muted was 3.07:1 on the old teal stop and text/muted on
        // a chip over it 3.16/2.12:1. Worst case is the raw stop (and the
        // chip wash composited over it), with no glass surface in between.
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Liquid)
        val stops = p.gradient.orEmpty()
        assertTrue("Liquid Dark has gradient stops", stops.isNotEmpty())
        assertAa("Liquid Dark muted on gradient", p.muted, stops)
        assertAa("Liquid Dark text on gradient", p.text, stops)
        val chipOverStops = stops.map { stop -> p.chip.compositeOver(stop) }
        assertAa("Liquid Dark text on chip/gradient", p.text, chipOverStops)
        assertAa("Liquid Dark muted on chip/gradient", p.muted, chipOverStops)
    }

    @Test
    fun `shared list warning foreground clears AA in light families`() {
        // Hunt5: SharedList warning text used the raw warning fill
        // (1.20:1 in Neo Light, 1.54 Metro Light, 2.39 Frost Light); it
        // now uses warningForeground like every other signal text.
        for (style in listOf(
            AppThemeStyle.NeoBrutalism, AppThemeStyle.Metro, AppThemeStyle.Frost,
            AppThemeStyle.Classic, AppThemeStyle.Liquid,
        )) {
            val p = resolvePalette(AppThemeMode.Light, style)
            assertAa("$style Light warningForeground", p.warningForeground, p.foregroundBackgrounds())
        }
    }

    @Test
    fun `metro badge fills carry AA text and neo dark outline is visible`() {
        val metro = resolvePalette(AppThemeMode.Light, AppThemeStyle.Metro)
        listOf(metro.primary, metro.success, metro.warning, metro.reminder, metro.danger, metro.muted)
            .forEach { fill ->
                assertAa("Metro badge text on $fill", contrastOn(fill), listOf(fill))
            }
        val neoDark = resolvePalette(AppThemeMode.Dark, AppThemeStyle.NeoBrutalism)
        listOf(neoDark.bg, neoDark.card, neoDark.surface, neoDark.elevated).forEach { surface ->
            assertTrue(
                "Neo dark border vs $surface",
                contrastRatio(neoDark.border, surface) >= 3f
            )
            assertTrue(
                "Neo dark shadow vs $surface",
                contrastRatio(NeoBrutalistDarkColorScheme.shadow, surface) >= 3f
            )
        }
    }

    @Test
    fun `custom saturated backgrounds get dark text and AA muted`() {
        for (background in listOf(Color(0xFF22C55E), Color(0xFFF59E0B))) {
            val p = resolvePalette(
                AppThemeMode.Dark,
                AppThemeStyle.Custom,
                custom = CustomThemeColors(backgroundStart = background)
            )
            assertTrue("saturated $background classified light", p.isLight)
            assertAa("custom $background text", p.text, p.foregroundBackgrounds())
            assertAa("custom $background muted", p.muted, p.foregroundBackgrounds())
        }
    }

    @Test
    fun `custom default gradient text and muted clear AA on both stops`() {
        val p = resolvePalette(
            AppThemeMode.Dark,
            AppThemeStyle.Custom,
            custom = CustomThemeColors(gradient = true)
        )
        assertAa("custom default text", p.text, p.foregroundBackgrounds())
        assertAa("custom default muted", p.muted, p.foregroundBackgrounds())
        assertAa("custom default accentForeground", p.accentForeground, p.foregroundBackgrounds())
    }

    @Test
    fun `custom high contrast saturated background keeps AA text`() {
        val p = resolvePalette(
            AppThemeMode.Dark,
            AppThemeStyle.Custom,
            custom = CustomThemeColors(
                backgroundStart = Color(0xFF22C55E),
                highContrast = true
            )
        )
        assertTrue(p.isNeoBrutalist)
        assertTrue(p.isLight)
        assertAa("custom HC text", p.text, p.foregroundBackgrounds())
        assertAa("custom HC muted", p.muted, p.foregroundBackgrounds())
        assertAa("custom HC onPrimary", p.onPrimary, listOf(p.primary))
    }
}
