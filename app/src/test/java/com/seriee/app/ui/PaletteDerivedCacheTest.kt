package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Derived palette tokens (*Foreground, onPrimary, gradient fills) are cached
 * per palette instance for performance. These pins prove the cache serves
 * exactly the values the uncached computation produced — the contrast
 * guarantees from #180/#181 must not move — and that copy() invalidates.
 */
class PaletteDerivedCacheTest {

    private fun representativePalettes(): List<Pair<String, SeriePalette>> {
        val result = mutableListOf<Pair<String, SeriePalette>>()
        for (style in AppThemeStyle.entries) {
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                result += "$style/$mode" to resolvePalette(mode, style)
            }
        }
        // Saturated custom colours exercise the binary-search path hardest.
        result += "Custom/saturated" to resolvePalette(
            AppThemeMode.Dark,
            AppThemeStyle.Custom,
            custom = CustomThemeColors(
                accent = Color(0xFF22C55E),
                backgroundStart = Color(0xFFF59E0B),
                backgroundEnd = Color(0xFF0EA5E9),
                gradient = true,
                glass = true
            )
        )
        return result
    }

    @Test
    fun `cached derived tokens equal direct computation on every palette`() {
        representativePalettes().forEach { (label, p) ->
            val backgrounds = p.foregroundBackgrounds()
            // Read twice: first read populates the cache, second must agree.
            repeat(2) {
                assertEquals("$label onPrimary", contrastOn(p.primary).let {
                    if (p.isCyber) contrastOnAll(listOf(p.primary), listOf(CyberColors.Void, Color.White)) else it
                }, p.onPrimary)
                assertEquals("$label onAccent", contrastOnAll(
                    listOf(p.accent),
                    if (p.isCyber) listOf(CyberColors.Void, Color.White) else listOf(Color.Black, Color.White)
                ), p.onAccent)
                assertEquals(
                    "$label onPrimaryAccent",
                    contrastOnAll(
                        listOf(p.primary, p.accent),
                        if (p.isCyber) listOf(CyberColors.Void, Color.White) else listOf(Color.Black, Color.White)
                    ),
                    p.onPrimaryAccent
                )
                assertEquals(
                    "$label primaryGradientFill",
                    accessibleForeground(p.primary, listOf(p.onPrimaryAccent)),
                    p.primaryGradientFill
                )
                assertEquals(
                    "$label accentGradientFill",
                    accessibleForeground(p.accent, listOf(p.onPrimaryAccent)),
                    p.accentGradientFill
                )
                assertEquals("$label primaryForeground", accessibleForeground(p.primary, backgrounds), p.primaryForeground)
                assertEquals("$label accentForeground", accessibleForeground(p.accent, backgrounds), p.accentForeground)
                assertEquals("$label successForeground", accessibleForeground(p.success, backgrounds), p.successForeground)
                assertEquals("$label warningForeground", accessibleForeground(p.warning, backgrounds), p.warningForeground)
                assertEquals("$label dangerForeground", accessibleForeground(p.danger, backgrounds), p.dangerForeground)
                assertEquals("$label infoForeground", accessibleForeground(p.info, backgrounds), p.infoForeground)
                assertEquals("$label reminderForeground", accessibleForeground(p.reminder, backgrounds), p.reminderForeground)
                assertEquals("$label starForeground", accessibleForeground(p.star, backgrounds), p.starForeground)
            }
        }
    }

    @Test
    fun `copy invalidates cached derived tokens`() {
        val dark = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Classic)
        val before = dark.primaryForeground
        // A copied palette with a different primary must not serve the
        // original instance's cached foreground.
        val recolored = dark.copy(primary = Color(0xFF22C55E))
        assertEquals(
            accessibleForeground(recolored.primary, recolored.foregroundBackgrounds()),
            recolored.primaryForeground
        )
        assertNotEquals(before, recolored.primaryForeground)
        // The original instance still serves its own value.
        assertEquals(before, dark.primaryForeground)
    }

    @Test
    fun `foregroundOnTint memo returns identical values`() {
        representativePalettes().forEach { (label, p) ->
            val first = p.foregroundOnTint(p.accent, 0.14f)
            val second = p.foregroundOnTint(p.accent, 0.14f)
            assertEquals("$label foregroundOnTint", first, second)
            assertEquals(
                "$label foregroundOnTint direct",
                accessibleForeground(
                    p.accent,
                    p.foregroundBackgrounds().map { background ->
                        p.accent.copy(alpha = 0.14f).compositeOver(background)
                    }
                ),
                first
            )
        }
    }
}
