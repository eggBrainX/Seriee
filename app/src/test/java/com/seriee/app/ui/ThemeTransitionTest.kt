package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the theme-transition seams: when a snapshot cross-fade starts,
 * restarts, or is suppressed entirely, when the outgoing frame is
 * captured (on demand, never continuously), and which theme changes
 * count as structural (snapshot) versus continuous colour tweaks
 * (colour fade only). The composable host itself is device-verified;
 * these pure decisions are the contract it relies on — in particular
 * that a locked or Reduce Motion switch can never produce an overlay,
 * and that a key change without a preceding capture snaps instead of
 * fading a stale layer.
 */
class ThemeTransitionTest {

    private fun palette(
        accent: Color = Color(0xFF3B82F6),
        isGlass: Boolean = false,
        isCyber: Boolean = false
    ): SeriePalette = SeriePalette(
        bg = Color.Black,
        card = Color.DarkGray,
        surface = Color.DarkGray,
        elevated = Color.Gray,
        chip = Color.Gray,
        border = Color.Gray,
        primary = accent,
        accent = accent,
        accentSoft = accent.copy(alpha = 0.16f),
        text = Color.White,
        muted = Color.LightGray,
        success = Color.Green,
        warning = Color.Yellow,
        danger = Color.Red,
        info = Color.Cyan,
        reminder = Color(0xFFF97316),
        star = Color.Yellow,
        isLight = false,
        isGlass = isGlass,
        isCyber = isCyber
    )

    private fun key(
        style: AppThemeStyle = AppThemeStyle.Classic,
        mode: AppThemeMode = AppThemeMode.Dark,
        isDark: Boolean = true,
        palette: SeriePalette = palette(),
        backdropPath: String? = null,
        customGradient: Boolean = false,
        highContrast: Boolean = false,
        backdropDim: Float? = null,
        backdropBlur: Float? = null,
        backdropOpacity: Float? = null,
        backdropIdentity: String? = null
    ): ThemeTransitionKey = themeTransitionKey(
        style, mode, isDark, palette, backdropPath,
        customGradient = customGradient,
        highContrast = highContrast,
        backdropDim = backdropDim,
        backdropBlur = backdropBlur,
        backdropOpacity = backdropOpacity,
        backdropIdentity = backdropIdentity
    )

    @Test
    fun `unchanged key never transitions`() {
        assertEquals(
            ThemeTransitionAction.None,
            decideThemeTransition(keyChanged = false, enabled = true, fading = false, hasCapture = false)
        )
        assertEquals(
            ThemeTransitionAction.None,
            decideThemeTransition(keyChanged = false, enabled = false, fading = true, hasCapture = true)
        )
    }

    @Test
    fun `structural change starts crossfade when enabled`() {
        assertEquals(
            ThemeTransitionAction.StartCrossfade,
            decideThemeTransition(keyChanged = true, enabled = true, fading = false, hasCapture = true)
        )
    }

    @Test
    fun `rapid repeat switch restarts instead of stacking`() {
        assertEquals(
            ThemeTransitionAction.RestartCrossfade,
            decideThemeTransition(keyChanged = true, enabled = true, fading = true, hasCapture = true)
        )
    }

    @Test
    fun `disabled transitions snap instantly even mid-fade`() {
        // Reduce Motion on, app locked, or library not loaded: no overlay
        // may be created, and an in-flight one is dropped.
        assertEquals(
            ThemeTransitionAction.SnapInstant,
            decideThemeTransition(keyChanged = true, enabled = false, fading = false, hasCapture = true)
        )
        assertEquals(
            ThemeTransitionAction.SnapInstant,
            decideThemeTransition(keyChanged = true, enabled = false, fading = true, hasCapture = true)
        )
    }

    @Test
    fun `style mode and dark flips change the key`() {
        val base = key()
        assertNotEquals(base, key(style = AppThemeStyle.Cyber, palette = palette(isCyber = true)))
        assertNotEquals(base, key(mode = AppThemeMode.Light, isDark = false))
        assertNotEquals(base, key(isDark = false))
        assertNotEquals(base, key(palette = palette(isGlass = true)))
        assertNotEquals(base, key(backdropPath = "/data/theme/backdrop.jpg"))
    }

    @Test
    fun `continuous colour tweaks keep the key`() {
        // Accent picks and Theme Studio sliders only move colours; the
        // colour cross-fade handles them without freezing a snapshot.
        val base = key()
        assertEquals(base, key(palette = palette(accent = Color(0xFFEF4444))))
        assertEquals(base, key(palette = palette(accent = Color(0xFF22C55E))))
    }

    @Test
    fun `key change without a capture snaps instead of fading stale layer`() {
        // First application, rotation during the capture window, or a
        // change that arrived while transitions were disabled: no
        // outgoing frame was recorded, so there is nothing to fade.
        assertEquals(
            ThemeTransitionAction.SnapInstant,
            decideThemeTransition(keyChanged = true, enabled = true, fading = false, hasCapture = false)
        )
        assertEquals(
            ThemeTransitionAction.SnapInstant,
            decideThemeTransition(keyChanged = true, enabled = true, fading = true, hasCapture = false)
        )
    }

    @Test
    fun `capture only for structural change with transitions enabled`() {
        val applied = key()
        val pending = key(style = AppThemeStyle.Cyber, palette = palette(isCyber = true))
        assertTrue(shouldCaptureThemeFrame(enabled = true, appliedKey = applied, pendingKey = pending))
        // Same key (colour tweaks): apply immediately, record nothing.
        assertFalse(shouldCaptureThemeFrame(enabled = true, appliedKey = applied, pendingKey = applied))
        // Reduce Motion / locked / not loaded: never capture.
        assertFalse(shouldCaptureThemeFrame(enabled = false, appliedKey = applied, pendingKey = pending))
    }

    @Test
    fun `custom structural changes change the key`() {
        // Gradient on/off, high contrast and backdrop tuning used to
        // hard-cut under the colour fade (#322).
        val base = key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg")
        assertNotEquals(base, key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", customGradient = true))
        assertNotEquals(base, key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", highContrast = true))
        assertNotEquals(
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropDim = 0.2f),
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropDim = 0.6f)
        )
        assertNotEquals(
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropBlur = 0f),
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropBlur = 12f)
        )
        assertNotEquals(
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropOpacity = 0.25f),
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropOpacity = 1f)
        )
        // Same path, different file (length/mtime): still structural.
        assertNotEquals(
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropIdentity = "/data/theme/bg.jpg|100|1"),
            key(style = AppThemeStyle.Custom, backdropPath = "/data/theme/bg.jpg", backdropIdentity = "/data/theme/bg.jpg|200|2")
        )
    }

    @Test
    fun `backdrop tuning inside one quantum keeps the key`() {
        // Studio slider micro-movement must not freeze a snapshot per tick.
        assertEquals(
            key(style = AppThemeStyle.Custom, backdropPath = "/bg.jpg", backdropDim = 0.30f, backdropOpacity = 0.70f),
            key(style = AppThemeStyle.Custom, backdropPath = "/bg.jpg", backdropDim = 0.31f, backdropOpacity = 0.71f)
        )
    }

    @Test
    fun `transition duration is shared and deliberate`() {
        // One clock for colour tokens and the snapshot overlay; long
        // enough to read as a morph, short enough to stay responsive.
        assertEquals(340, ThemeTransition.DURATION_MS)
    }
}
