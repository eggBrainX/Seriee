package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Poster-following accent (#458): the override touches only
 * primary/accent/accentSoft, the null path is identity (theme/custom
 * accent respected exactly), and every derived text token stays WCAG AA
 * for arbitrary poster colours in every style, light and dark.
 */
class PosterAccentTest {

    private val posterColors = listOf(
        Color(0xFFE11D48), // vivid red
        Color(0xFFFACC15), // pale yellow (worst case on light surfaces)
        Color(0xFF1D4ED8), // deep blue
        Color(0xFF16A34A), // green
        Color(0xFFF8FAFC), // near-white artwork
        Color(0xFF111827)  // near-black artwork
    )

    @Test
    fun nullPosterColorIsIdentity() {
        for (style in AppThemeStyle.entries) {
            val base = resolvePalette(AppThemeMode.Dark, style)
            assertSame("$style", base, applyPosterAccent(base, null))
        }
        // A custom accent survives untouched while the toggle is off.
        val custom = resolvePalette(
            AppThemeMode.Dark,
            AppThemeStyle.Custom,
            custom = CustomThemeColors(accent = Color(0xFF123456))
        )
        assertEquals(Color(0xFF123456), applyPosterAccent(custom, null).accent)
    }

    @Test
    fun overrideTouchesOnlyAccentTokens() {
        val base = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Classic)
        val poster = Color(0xFFE11D48)
        val result = applyPosterAccent(base, poster)
        assertEquals(poster, result.primary)
        assertEquals(poster, result.accent)
        assertEquals(0.16f, result.accentSoft.alpha, 0.001f)
        // Everything else is the theme's, byte for byte.
        assertEquals(base.bg, result.bg)
        assertEquals(base.card, result.card)
        assertEquals(base.surface, result.surface)
        assertEquals(base.text, result.text)
        assertEquals(base.muted, result.muted)
        assertEquals(base.success, result.success)
        assertEquals(base.warning, result.warning)
        assertEquals(base.danger, result.danger)
        assertEquals(base.isLight, result.isLight)
        assertEquals(base.isGlass, result.isGlass)
    }

    @Test
    fun derivedTextTokensStayAaForAnyPosterColor() {
        for (style in AppThemeStyle.entries) {
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                val base = resolvePalette(mode, style)
                for (poster in posterColors) {
                    val p = applyPosterAccent(base, poster)
                    val label = "$style/$mode/$poster"
                    assertTrue(
                        "$label onPrimary",
                        contrastRatio(p.onPrimary, p.primary) >= 4.5f
                    )
                    assertTrue(
                        "$label onAccent",
                        contrastRatio(p.onAccent, p.accent) >= 4.5f
                    )
                    for (background in p.foregroundBackgrounds()) {
                        assertTrue(
                            "$label primaryForeground on $background",
                            contrastRatio(p.primaryForeground, background) >= 4.5f
                        )
                        assertTrue(
                            "$label accentForeground on $background",
                            contrastRatio(p.accentForeground, background) >= 4.5f
                        )
                    }
                }
            }
        }
    }

    @Test
    fun accentSoftHonoursNeoAndReduceTransparency() {
        val poster = Color(0xFF16A34A)
        val neo = applyPosterAccent(
            resolvePalette(AppThemeMode.Light, AppThemeStyle.NeoBrutalism),
            poster
        )
        assertEquals(1f, neo.accentSoft.alpha, 0.001f)

        val flattened = applyPosterAccent(
            resolvePalette(
                AppThemeMode.Dark,
                AppThemeStyle.Frost,
                reduceTransparency = true
            ),
            poster
        )
        assertEquals(1f, flattened.accentSoft.alpha, 0.001f)
    }

    @Test
    fun translucentPosterColorIsForcedOpaque() {
        val base = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Classic)
        val result = applyPosterAccent(base, Color(0x80E11D48))
        assertEquals(1f, result.primary.alpha, 0.001f)
        assertEquals(1f, result.accent.alpha, 0.001f)
    }

    @Test
    fun metroAndCyberSingletonsFollowPosterOverride() {
        // Tiles/glows read the singletons, not the palette (hunt4-I).
        val poster = Color(0xFFE11D48)
        try {
            MetroColors.setAccent(MetroAccent.Cyan)
            CyberColors.setAccent(CyberAccent.Cyan)
            MetroColors.setPosterOverride(poster)
            CyberColors.setPosterOverride(poster)
            assertEquals(poster, MetroColors.accent)
            assertEquals(poster, CyberColors.accent)
            // The Cyber duotone pair stays the chosen neon partner.
            assertEquals(CyberAccent.Cyan.pair, CyberColors.pair)
        } finally {
            MetroColors.setPosterOverride(null)
            CyberColors.setPosterOverride(null)
        }
        assertEquals(MetroAccent.Cyan.color, MetroColors.accent)
        assertEquals(CyberAccent.Cyan.color, CyberColors.accent)
    }
}
