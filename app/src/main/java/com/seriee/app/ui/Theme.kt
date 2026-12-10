package com.seriee.app.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.CustomThemeExtras
import java.util.Locale

object SerieColors {
    val Blue400 = Color(0xFF60A5FA)
    val Blue500 = Color(0xFF3B82F6)
    val Blue600 = Color(0xFF2563EB)
    val Indigo500 = Color(0xFF6366F1)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFF87171)
    val Orange = Color(0xFFFB923C)
    val Magenta = Color(0xFFF0559B)
    val Violet = Color(0xFF8B5CF6)
    val Cyan = Color(0xFF06B6D4)
}

/**
 * Resolved design tokens for the active theme.
 *
 * [accent] mirrors [primary] for every built-in style so the wordmark, badges,
 * selection tints and gradients stay in sync. It only diverges for
 * [AppThemeStyle.Custom], where the user picks their own accent.
 */
@Immutable
data class SeriePalette(
    val bg: Color,
    val card: Color,
    val surface: Color,
    val elevated: Color,
    val chip: Color,
    val border: Color,
    val primary: Color,
    val accent: Color,
    val accentSoft: Color,
    /** Text/icon colour that stays readable on [accent] and [primary]. */
    val onAccent: Color,
    val text: Color,
    val muted: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    /** Informational blue, used for badges that are not the primary CTA. */
    val info: Color,
    /** Reminder / release-date orange. */
    val reminder: Color,
    /** Rating stars and highlights. */
    val star: Color,
    val isLight: Boolean,
    val gradient: List<Color>? = null,
    val isGlass: Boolean = false,
    /** Liquid Glass style: enables optical lens refraction & chromatic dispersion. */
    val isLiquidGlass: Boolean = false,
    /** Liquid style: the background gradient slowly drifts. */
    val animatedGradient: Boolean = false,
    /** Neo-Brutalism style: crisp borders, hard offset shadows, tactile press physics. */
    val isNeoBrutalist: Boolean = false,
    /** Metro style: flat solid tiles, square corners, light type, no chrome effects. */
    val isMetro: Boolean = false,
    /** Cyber style: neon terminal, chamfered panels, mono type, grid + CRT backdrop. */
    val isCyber: Boolean = false,
    /**
     * Cyber glow, scanlines and the boot sweep. Switched off by "Reduce
     * transparency" (see [opaque]); shapes, type and colours stay.
     */
    val cyberEffects: Boolean = true,
    /**
     * True when this palette was flattened by "Reduce transparency" (see
     * [opaque]). Backdrop decisions that live outside the palette — the
     * custom background photo and the overflow popup's window blur — read
     * this so they switch off together with the translucent surfaces.
     */
    val reduceTransparency: Boolean = false
)

/** User-controlled colours and surface treatment for [AppThemeStyle.Custom]. */
@Immutable
data class CustomThemeColors(
    val accent: Color = SerieColors.Blue500,
    val backgroundStart: Color = Color(0xFF1D4ED8),
    val backgroundEnd: Color = Color(0xFF7C2A64),
    val gradient: Boolean = false,
    /** Translucent surfaces that let the custom background show through. */
    val glass: Boolean = false,
    /** Neo-Brutalist surface treatment: hard borders, shadows and bold type. */
    val highContrast: Boolean = false,
    /** Per-token colour overrides and background image settings. */
    val extras: CustomThemeExtras = CustomThemeExtras()
)

/** Background image currently painted behind the whole app, if any. */
@Immutable
data class ThemeBackdrop(val path: String, val dim: Float, val blurDp: Float)

val LocalThemeBackdrop = staticCompositionLocalOf<ThemeBackdrop?> { null }

private fun basePalette(
    bg: Color,
    card: Color,
    surface: Color,
    elevated: Color,
    chip: Color,
    border: Color,
    primary: Color,
    accent: Color,
    text: Color,
    muted: Color,
    success: Color,
    warning: Color,
    danger: Color,
    isLight: Boolean,
    info: Color = primary,
    reminder: Color = warning,
    star: Color = warning,
    gradient: List<Color>? = null,
    isGlass: Boolean = false,
    isLiquidGlass: Boolean = false,
    animatedGradient: Boolean = false,
    isNeoBrutalist: Boolean = false,
    isMetro: Boolean = false,
    isCyber: Boolean = false
) = SeriePalette(
    bg = bg,
    card = card,
    surface = surface,
    elevated = elevated,
    chip = chip,
    border = border,
    primary = primary,
    accent = accent,
    accentSoft = accent.copy(alpha = if (isNeoBrutalist) 1f else 0.16f),
    onAccent = when {
        isNeoBrutalist -> neoContrastOn(accent)
        isCyber -> cyberContrastOn(accent)
        else -> contrastOn(accent)
    },
    text = text,
    muted = muted,
    success = success,
    warning = warning,
    danger = danger,
    info = info,
    reminder = reminder,
    star = star,
    isLight = isLight,
    gradient = gradient,
    isGlass = isGlass,
    isLiquidGlass = isLiquidGlass,
    animatedGradient = animatedGradient,
    isNeoBrutalist = isNeoBrutalist,
    isMetro = isMetro,
    isCyber = isCyber
)

// ------------------------------------------------------------------ palettes

private val ClassicDark = basePalette(
    bg = Color(0xFF0A0F18),
    card = Color(0xFF151E2D),
    surface = Color(0xFF111826),
    elevated = Color(0xFF1A2434),
    chip = Color(0xFF1C2739),
    border = Color(0xFF233047),
    primary = Color(0xFF3B82F6),
    accent = Color(0xFF3B82F6),
    text = Color(0xFFF2F6FC),
    muted = Color(0xFF8C9EB5),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    info = Color(0xFF60A5FA),
    reminder = Color(0xFFFB923C),
    star = Color(0xFFFBBF24),
    isLight = false
)

private val ClassicLight = basePalette(
    bg = Color(0xFFF7F9FC),
    card = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFFFFFFF),
    chip = Color(0xFFEEF2F7),
    border = Color(0xFFE3E9F2),
    primary = Color(0xFF2563EB),
    accent = Color(0xFF2563EB),
    text = Color(0xFF0F172A),
    muted = Color(0xFF64748B),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    danger = Color(0xFFDC2626),
    info = Color(0xFF2563EB),
    reminder = Color(0xFFEA580C),
    star = Color(0xFFD97706),
    isLight = true
)

private val AmoledDark = basePalette(
    bg = Color(0xFF000000),
    card = Color(0xFF0A0A0A),
    surface = Color(0xFF070707),
    elevated = Color(0xFF111111),
    chip = Color(0xFF141414),
    border = Color(0xFF222222),
    primary = Color(0xFF3B82F6),
    accent = Color(0xFF3B82F6),
    text = Color(0xFFFFFFFF),
    muted = Color(0xFF9CA3AF),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    info = Color(0xFF60A5FA),
    reminder = Color(0xFFFB923C),
    star = Color(0xFFFBBF24),
    isLight = false
)

private val AmoledLight = basePalette(
    bg = Color(0xFFFFFFFF),
    card = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFFFFFFF),
    chip = Color(0xFFF2F2F2),
    border = Color(0xFFD4D4D4),
    primary = Color(0xFF1D4ED8),
    accent = Color(0xFF1D4ED8),
    text = Color(0xFF000000),
    muted = Color(0xFF5B5B5B),
    success = Color(0xFF047857),
    warning = Color(0xFFB45309),
    danger = Color(0xFFB91C1C),
    info = Color(0xFF1D4ED8),
    reminder = Color(0xFFC2410C),
    star = Color(0xFFB45309),
    isLight = true
)

// Frost is the matte member of the glass family: a static, neutral slate
// gradient (no colour drift, no pink/plum), milkier higher-opacity surfaces,
// and a desaturated steel-blue accent. Liquid Glass is the colourful one.
private val FrostDark = basePalette(
    bg = Color(0xFF0B1220),
    card = Color(0xBF1C2836),
    surface = Color(0xD9162231),
    elevated = Color(0xF21E2A3C),
    chip = Color(0x80222F42),
    border = Color(0x29FFFFFF),
    primary = Color(0xFF82A6CC),
    accent = Color(0xFF82A6CC),
    text = Color(0xFFF8FAFC),
    muted = Color(0xFFA5B4C8),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    info = Color(0xFF93B4D8),
    reminder = Color(0xFFFDBA74),
    star = Color(0xFFFCD34D),
    isLight = false,
    gradient = listOf(Color(0xFF1B2635), Color(0xFF0B1220), Color(0xFF26334A)),
    isGlass = true
)

private val FrostLight = basePalette(
    bg = Color(0xFFE9EDF3),
    card = Color(0xD9FFFFFF),
    surface = Color(0xE6FFFFFF),
    elevated = Color(0xF5FFFFFF),
    chip = Color(0xA8DFE6EE),
    border = Color(0xFFB7C3D4),
    primary = Color(0xFF3D5A80),
    accent = Color(0xFF3D5A80),
    text = Color(0xFF0F172A),
    muted = Color(0xFF52627A),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    danger = Color(0xFFDC2626),
    info = Color(0xFF476C8F),
    reminder = Color(0xFFEA580C),
    star = Color(0xFFD97706),
    isLight = true,
    gradient = listOf(Color(0xFFD8E0EB), Color(0xFFF2F4F8), Color(0xFFE2E8F1)),
    isGlass = true
)

// Liquid is the vivid member of the glass family: a saturated aurora
// gradient that slowly drifts, low-opacity surfaces so the colours bleed
// through, bright borders, and a strong specular sheen (see liquidGlass).
private val LiquidDark = basePalette(
    bg = Color(0xFF050914),
    card = Color(0x401E293B),
    surface = Color(0xBF0D1526),
    elevated = Color(0xD9172238),
    chip = Color(0x38FFFFFF),
    border = Color(0x59FFFFFF),
    primary = Color(0xFF2F6BEE),
    accent = Color(0xFF2FB9EC),
    text = Color(0xFFF8FAFF),
    muted = Color(0xFFC2D0E6),
    success = Color(0xFF30D158),
    warning = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    info = Color(0xFF64D2FF),
    reminder = Color(0xFFFF9F0A),
    star = Color(0xFFFFD60A),
    isLight = false,
    gradient = listOf(Color(0xFF1E50C8), Color(0xFF070D1D), Color(0xFF0E7C9C), Color(0xFF9D2BB5)),
    isGlass = true,
    isLiquidGlass = true,
    animatedGradient = true
)

private val LiquidLight = basePalette(
    // Light Liquid: the background stays bright so text is always
    // readable, but it carries soft pastel colour (blue / lavender /
    // pink tints + the stronger primary/accent orbs) — a near-white
    // background gave the lens nothing to refract and every surface
    // read as flat grey (owner device-test). Surfaces are clear white
    // glass so the colour shows through them.
    bg = Color(0xFFEDF2F9),
    card = Color(0x66FFFFFF),
    surface = Color(0x99FFFFFF),
    elevated = Color(0xE6FFFFFF),
    chip = Color(0x40FFFFFF),
    border = Color(0xFFC7D3E4),
    primary = Color(0xFF1C4FD7),
    accent = Color(0xFF0284C7),
    text = Color(0xFF0A1220),
    muted = Color(0xFF3A4763),
    success = Color(0xFF10B981),
    warning = Color(0xFFF59E0B),
    danger = Color(0xFFFF3B30),
    info = Color(0xFF0284C7),
    reminder = Color(0xFFFF6B00),
    star = Color(0xFFF59E0B),
    isLight = true,
    gradient = listOf(Color(0xFFD9E9FC), Color(0xFFE6E1FB), Color(0xFFFCE7F1)),
    isGlass = true,
    isLiquidGlass = true,
    animatedGradient = true
)

private val NeoBrutalistLight: SeriePalette get() = basePalette(
    bg = NeoBrutalistColors.Cream,
    card = NeoBrutalistColors.PureWhite,
    surface = NeoBrutalistColors.PureWhite,
    elevated = NeoBrutalistColors.OffWhite,
    chip = NeoBrutalistColors.OffWhite,
    border = NeoBrutalistColors.Black,
    primary = NeoBrutalistColors.Yellow,
    accent = NeoBrutalistColors.Secondary,
    text = NeoBrutalistColors.Black,
    muted = NeoBrutalistColors.LightMuted,
    success = NeoBrutalistColors.Mint,
    warning = NeoBrutalistColors.StarYellow,
    danger = NeoBrutalistColors.CoralRed,
    info = NeoBrutalistColors.SkyBlue,
    reminder = NeoBrutalistColors.Secondary,
    star = NeoBrutalistColors.StarYellow,
    isLight = true,
    isNeoBrutalist = true
)

private val NeoBrutalistDark: SeriePalette get() = basePalette(
    bg = NeoBrutalistColors.DarkBackground,
    card = NeoBrutalistColors.DarkSurface,
    surface = NeoBrutalistColors.DarkSurface,
    elevated = NeoBrutalistColors.DarkElevated,
    chip = NeoBrutalistColors.DarkElevated,
    border = NeoBrutalistColors.Black,
    primary = NeoBrutalistColors.Yellow,
    accent = NeoBrutalistColors.Secondary,
    text = NeoBrutalistColors.Cream,
    muted = NeoBrutalistColors.DarkMuted,
    success = NeoBrutalistColors.Mint,
    warning = NeoBrutalistColors.StarYellow,
    danger = NeoBrutalistColors.CoralRed,
    info = NeoBrutalistColors.SkyBlue,
    reminder = NeoBrutalistColors.Secondary,
    star = NeoBrutalistColors.StarYellow,
    isLight = false,
    isNeoBrutalist = true
)

/*
 * Metro: a pure black or white canvas with solid grey tiles and a single accent.
 * Borders are fully transparent on purpose: Metro separates things with space
 * and colour, never with outlines, so every existing hairline simply vanishes.
 */
private val MetroDark: SeriePalette get() = basePalette(
    bg = Color(0xFF000000),
    card = Color(0xFF1F1F1F),
    surface = Color(0xFF141414),
    elevated = Color(0xFF2B2B2B),
    chip = Color(0xFF2D2D2D),
    border = Color.Transparent,
    primary = MetroColors.accent,
    accent = MetroColors.accent,
    text = Color(0xFFFFFFFF),
    muted = Color(0xFFA8A8A8),
    success = MetroColors.Green,
    warning = MetroColors.Amber,
    danger = MetroColors.Red,
    isLight = false,
    info = MetroColors.Cyan,
    reminder = MetroColors.Orange,
    star = MetroColors.Amber,
    isMetro = true
)

private val MetroLight: SeriePalette get() = basePalette(
    bg = Color(0xFFFFFFFF),
    card = Color(0xFFE6E6E6),
    surface = Color(0xFFF2F2F2),
    elevated = Color(0xFFDADADA),
    chip = Color(0xFFDCDCDC),
    border = Color.Transparent,
    primary = MetroColors.accent,
    accent = MetroColors.accent,
    text = Color(0xFF000000),
    muted = Color(0xFF5C5C5C),
    success = MetroColors.Green,
    warning = MetroColors.Amber,
    danger = MetroColors.Red,
    isLight = true,
    info = MetroColors.Cyan,
    reminder = MetroColors.Orange,
    star = MetroColors.Amber,
    isMetro = true
)

/*
 * Cyber: a neon terminal. The dark palette is a void-black canvas with deep navy
 * panels; borders are the neon accent at low strength so every hairline in the
 * app glows faintly in the chosen colour. Signal colours (success / warning /
 * danger) are deliberately hot: they read as status lights on a console.
 * The light palette is a printed blueprint: pale paper, ink-dark accent, no glow.
 */
private val CyberDark: SeriePalette get() = basePalette(
    bg = CyberColors.Void,
    card = CyberColors.Panel,
    surface = CyberColors.Bar,
    elevated = CyberColors.PanelHigh,
    chip = CyberColors.Inset,
    border = CyberColors.accent.copy(alpha = 0.50f).compositeOver(CyberColors.Void),
    primary = CyberColors.accent,
    accent = CyberColors.accent,
    text = CyberColors.Ink,
    muted = CyberColors.Dim,
    success = CyberColors.Green,
    warning = CyberColors.Yellow,
    danger = CyberColors.Red,
    isLight = false,
    info = CyberColors.Cyan,
    reminder = CyberColors.Orange,
    star = CyberColors.Gold,
    isCyber = true
)

private val CyberLight: SeriePalette get() = basePalette(
    bg = CyberColors.PaperBg,
    card = CyberColors.PaperCard,
    surface = CyberColors.PaperSurface,
    elevated = Color(0xFFFFFFFF),
    chip = CyberColors.PaperChip,
    border = cyberInk(CyberColors.accent).copy(alpha = 0.45f).compositeOver(CyberColors.PaperBg),
    primary = cyberInk(CyberColors.accent),
    accent = cyberInk(CyberColors.accent),
    text = CyberColors.PaperInk,
    muted = CyberColors.PaperDim,
    success = Color(0xFF00774C),
    warning = Color(0xFF8F5600),
    danger = Color(0xFFC4123F),
    isLight = true,
    info = Color(0xFF00668A),
    reminder = Color(0xFFB3470A),
    star = Color(0xFF8F5600),
    isCyber = true
)

// ------------------------------------------------------------------ resolving

/**
 * Accessibility: flatten every translucent surface onto [bg].
 *
 * The border and [accentSoft] are composited with their own alpha intact —
 * forcing alpha to 1 first would turn Frost/Liquid's translucent white
 * borders solid white (and Custom's dark glass border solid near-black).
 * The background gradient goes too: flattened cards over a vivid aurora
 * still leave text sitting on a busy, shifting backdrop. The
 * [SeriePalette.reduceTransparency] flag lets the custom photo backdrop
 * and the overflow popup's window blur switch off with the surfaces.
 */
fun SeriePalette.opaque(): SeriePalette {
    // Cyber surfaces are already opaque; "reduce transparency" there means
    // no glow, no scanlines, no boot sweep.
    if (isCyber) return copy(cyberEffects = false, reduceTransparency = true)
    return copy(
        card = card.compositeOver(bg),
        surface = surface.compositeOver(bg),
        elevated = elevated.compositeOver(bg),
        chip = chip.compositeOver(bg),
        border = border.compositeOver(bg),
        accentSoft = accentSoft.compositeOver(bg),
        gradient = null,
        isGlass = false,
        isLiquidGlass = false,
        animatedGradient = false,
        reduceTransparency = true
    )
}

/**
 * Container colour for popup windows (Look & Feel, dropdown fields) that
 * float over arbitrary content with no blur/dim behind them.
 *
 * Glass palettes keep their elevated tint, but with an alpha floor
 * composited over [SeriePalette.bg]: a Custom glass theme with a
 * background image at minimum surface opacity drops `elevated` to ~0.31
 * alpha, which left switch-row/menu text floating over the photo or
 * poster grid underneath. The overflow menu is the one exception — it
 * has a real blur/dim backdrop, so it keeps the translucent card.
 * Non-glass styles (and Reduce Transparency, which clears `isGlass`)
 * keep their solid surface exactly as before.
 */
fun SeriePalette.popupContainerColor(): Color = when {
    isNeoBrutalist -> surface
    isGlass -> elevated.copy(alpha = maxOf(elevated.alpha, 0.92f)).compositeOver(bg)
    else -> surface
}

/** WCAG relative-contrast text colour for a filled surface. */
fun contrastOn(background: Color): Color =
    if (background.luminance() > 0.55f) Color(0xFF0F172A) else Color.White

/** Neo-Brutalist contrast: pure black on all bright & pastel pop surfaces. */
fun neoContrastOn(background: Color): Color =
    if (background.luminance() > 0.25f) NeoBrutalistColors.Black else Color.White

/** WCAG contrast ratio between two opaque colours (1..21). */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    val lighter = maxOf(la, lb)
    val darker = minOf(la, lb)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/** Minimum 3:1 keeps accents readable as UI colours. */
fun SeriePalette.hasReadableAccent(): Boolean =
    contrastRatio(accent, bg) >= 3f

/** Builds a palette from the user's custom colours and surface treatment. */
private fun customPalette(custom: CustomThemeColors): SeriePalette =
    applyCustomExtras(baseCustomPalette(custom), custom.extras)

/** Layers per-token overrides and the image-friendly translucency on a base palette. */
internal fun applyCustomExtras(base: SeriePalette, x: CustomThemeExtras): SeriePalette {
    var p = base
    fun color(v: Long?): Color? = v?.let { Color(it.toInt()) }
    color(x.text)?.let { p = p.copy(text = it) }
    color(x.muted)?.let { p = p.copy(muted = it) }
    color(x.border)?.let { p = p.copy(border = it) }
    color(x.success)?.let { p = p.copy(success = it) }
    color(x.warning)?.let { p = p.copy(warning = it) }
    color(x.danger)?.let { p = p.copy(danger = it) }
    color(x.info)?.let { p = p.copy(info = it) }
    color(x.reminder)?.let { p = p.copy(reminder = it) }
    color(x.star)?.let { p = p.copy(star = it) }
    color(x.card)?.let { p = p.copy(card = it) }
    color(x.surface)?.let { surface ->
        p = p.copy(
            surface = surface,
            elevated = surface,
            chip = p.text.copy(alpha = 0.08f).compositeOver(surface)
        )
    }
    if (x.hasImage) {
        // Let the picture show through every card without touching the hues.
        val o = x.surfaceOpacity.coerceIn(0.25f, 1f)
        p = p.copy(
            card = p.card.copy(alpha = p.card.alpha * o),
            surface = p.surface.copy(alpha = p.surface.alpha * (o + 0.1f).coerceAtMost(1f)),
            elevated = p.elevated.copy(alpha = p.elevated.alpha * (o + 0.18f).coerceAtMost(1f)),
            chip = p.chip.copy(alpha = p.chip.alpha * o)
        )
    }
    return p
}

private fun baseCustomPalette(custom: CustomThemeColors): SeriePalette {
    val bg = custom.backgroundStart
    val accent = custom.accent
    val light = bg.luminance() > 0.5f
    val gradient = if (custom.gradient) listOf(bg, custom.backgroundEnd) else null

    // High contrast borrows the Neo-Brutalist tokens, keeping the user's
    // accent and background so it still feels like their own theme.
    if (custom.highContrast) {
        val neo = if (light) NeoBrutalistLight else NeoBrutalistDark
        return neo.copy(
            bg = bg,
            card = if (light) NeoBrutalistColors.PureWhite else NeoBrutalistColors.DarkSurface,
            surface = if (light) NeoBrutalistColors.PureWhite else NeoBrutalistColors.DarkSurface,
            elevated = if (light) NeoBrutalistColors.OffWhite else NeoBrutalistColors.DarkElevated,
            chip = if (light) NeoBrutalistColors.OffWhite else NeoBrutalistColors.DarkElevated,
            primary = accent,
            accent = accent,
            accentSoft = accent,
            onAccent = neoContrastOn(accent),
            text = if (light) NeoBrutalistColors.Black else NeoBrutalistColors.Cream,
            muted = if (light) NeoBrutalistColors.LightMuted else NeoBrutalistColors.DarkMuted,
            gradient = gradient
        )
    }

    val text = if (light) Color(0xFF0F172A) else Color(0xFFF2F6FC)
    val muted = if (light) Color(0xFF52627A) else Color(0xFF94A3B8)
    // Composite white over the base colour for opaque solid surfaces.
    fun solid(alpha: Float): Color = Color.White.copy(alpha = alpha).compositeOver(bg)
    val glassTint = if (light) Color.White else Color(0xFF070B12)

    val card = if (custom.glass) glassTint.copy(alpha = if (light) 0.55f else 0.45f)
        else solid(if (light) 0.88f else 0.10f)
    val surface = if (custom.glass) glassTint.copy(alpha = if (light) 0.68f else 0.58f)
        else solid(if (light) 0.94f else 0.14f)
    val elevated = if (custom.glass) glassTint.copy(alpha = if (light) 0.82f else 0.72f)
        else solid(if (light) 0.99f else 0.18f)
    val chip = if (custom.glass) glassTint.copy(alpha = if (light) 0.42f else 0.34f)
        else solid(if (light) 0.78f else 0.07f)
    val border = if (custom.glass) {
        if (light) Color(0xFF0F172A).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.16f)
    } else {
        if (light) Color(0xFF0F172A).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.12f)
    }

    return basePalette(
        bg = bg,
        card = card,
        surface = surface,
        elevated = elevated,
        chip = chip,
        border = border,
        primary = accent,
        accent = accent,
        text = text,
        muted = muted,
        success = if (light) Color(0xFF059669) else Color(0xFF34D399),
        warning = if (light) Color(0xFFD97706) else Color(0xFFFBBF24),
        danger = if (light) Color(0xFFDC2626) else Color(0xFFF87171),
        info = accent,
        reminder = if (light) Color(0xFFEA580C) else Color(0xFFFB923C),
        star = if (light) Color(0xFFD97706) else Color(0xFFFBBF24),
        isLight = light,
        gradient = gradient,
        isGlass = custom.glass,
        isLiquidGlass = custom.glass
    )
}

/** Resolves the concrete palette for a mode/style pair. */
fun resolvePalette(
    mode: AppThemeMode,
    style: AppThemeStyle,
    systemDark: Boolean = false,
    custom: CustomThemeColors = CustomThemeColors(),
    dynamicScheme: ColorScheme? = null,
    reduceTransparency: Boolean = false
): SeriePalette {
    val dark = when (mode) {
        AppThemeMode.System -> systemDark
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    }
    val resolved = when (style) {
        AppThemeStyle.Classic -> if (dark) ClassicDark else ClassicLight
        AppThemeStyle.Amoled -> if (dark) AmoledDark else AmoledLight
        AppThemeStyle.Frost -> if (dark) FrostDark else FrostLight
        AppThemeStyle.Liquid -> if (dark) LiquidDark else LiquidLight
        AppThemeStyle.MaterialYou ->
            dynamicScheme?.let { paletteFromScheme(it) }
                ?: (if (dark) ClassicDark else ClassicLight)
        AppThemeStyle.Custom -> customPalette(custom)
        AppThemeStyle.NeoBrutalism -> if (dark) NeoBrutalistDark else NeoBrutalistLight
        AppThemeStyle.Metro -> if (dark) MetroDark else MetroLight
        AppThemeStyle.Cyber -> if (dark) CyberDark else CyberLight
    }
    return if (reduceTransparency) resolved.opaque() else resolved
}

/** Preview palette for the theme picker swatches. */
fun previewPalette(
    mode: AppThemeMode,
    style: AppThemeStyle,
    systemDark: Boolean,
    custom: CustomThemeColors = CustomThemeColors(),
    dynamicScheme: ColorScheme? = null,
    reduceTransparency: Boolean = false
): SeriePalette = resolvePalette(
    mode, style, systemDark, custom, dynamicScheme, reduceTransparency
)

// ------------------------------------------------------------- Material You

/** Builds Seriee tokens from a wallpaper-derived Material 3 scheme. */
fun paletteFromScheme(scheme: ColorScheme): SeriePalette {
    val dark = scheme.background.luminance() < 0.45f
    return SeriePalette(
        bg = scheme.background,
        card = scheme.surfaceContainer,
        surface = scheme.surface,
        elevated = scheme.surfaceContainerHigh,
        chip = scheme.surfaceContainerHighest,
        border = scheme.outlineVariant,
        primary = scheme.primary,
        accent = scheme.primary,
        accentSoft = scheme.primary.copy(alpha = 0.16f),
        onAccent = contrastOn(scheme.primary),
        text = scheme.onBackground,
        muted = scheme.onSurfaceVariant,
        success = if (dark) Color(0xFF34D399) else Color(0xFF059669),
        warning = if (dark) Color(0xFFFBBF24) else Color(0xFFD97706),
        danger = scheme.error,
        info = scheme.primary,
        reminder = if (dark) Color(0xFFFB923C) else Color(0xFFEA580C),
        star = if (dark) Color(0xFFFBBF24) else Color(0xFFD97706),
        isLight = !dark
    )
}

/**
 * Dynamic colour scheme for [AppThemeStyle.MaterialYou]. Returns null on
 * Android 11 and below, where the picker falls back to Classic colours.
 */
@Composable
fun rememberMaterialYouScheme(enabled: Boolean, dark: Boolean): ColorScheme? {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val context = LocalContext.current
    return remember(context, dark) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
}

// ------------------------------------------------------------- Material theme

private fun Color.onto(base: Color, alpha: Float): Color =
    copy(alpha = alpha).compositeOver(base)

/** Complete Material 3 scheme so stock components never fall back to purple. */
internal fun schemeFor(p: SeriePalette): ColorScheme {
    if (p.isMetro) return metroColorScheme(p)
    if (p.isCyber) return cyberColorScheme(p)
    if (p.isNeoBrutalist) {
        // Start from the stock Neo scheme, then lay the resolved palette
        // over it. For the Neo style itself every overridden token already
        // equals the stock value, so nothing changes; for Custom high
        // contrast (which borrows the Neo treatment but keeps the user's
        // accent/background/extras) stock components now follow the user
        // accent instead of the Neo tone.
        val base = (if (p.isLight) NeoBrutalistLightColorScheme else NeoBrutalistDarkColorScheme)
            .toMaterialColorScheme()
        return base.copy(
            primary = p.primary,
            onPrimary = p.onAccent,
            primaryContainer = p.primary,
            onPrimaryContainer = p.onAccent,
            inversePrimary = p.primary,
            background = p.bg,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.chip,
            onSurfaceVariant = p.muted,
            error = p.danger,
            outline = p.border,
            outlineVariant = p.border,
            surfaceBright = p.elevated,
            surfaceDim = p.bg,
            surfaceContainerLowest = p.bg,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.card,
            surfaceContainerHigh = p.elevated,
            surfaceContainerHighest = p.chip
        )
    }
    val onPrimary = contrastOn(p.primary)
    val onDanger = contrastOn(p.danger)
    val inverseSurface = if (p.isLight) Color(0xFF0F172A) else Color(0xFFF2F6FC)
    val inverseOnSurface = contrastOn(inverseSurface)
    return if (p.isLight) {
        lightColorScheme(
            primary = p.primary,
            onPrimary = onPrimary,
            primaryContainer = p.primary.onto(p.surface, 0.14f),
            onPrimaryContainer = p.text,
            inversePrimary = p.primary.onto(p.bg, 0.7f),
            secondary = p.accent,
            onSecondary = p.onAccent,
            secondaryContainer = p.accent.onto(p.surface, 0.14f),
            onSecondaryContainer = p.text,
            tertiary = p.info,
            onTertiary = contrastOn(p.info),
            tertiaryContainer = p.info.onto(p.surface, 0.14f),
            onTertiaryContainer = p.text,
            background = p.bg,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.chip,
            onSurfaceVariant = p.muted,
            surfaceTint = p.primary,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            error = p.danger,
            onError = onDanger,
            errorContainer = p.danger.onto(p.surface, 0.14f),
            onErrorContainer = p.danger,
            outline = p.border,
            outlineVariant = p.border.copy(alpha = 0.6f).compositeOver(p.bg),
            scrim = Color.Black,
            surfaceBright = p.elevated,
            surfaceDim = p.bg,
            surfaceContainerLowest = p.bg,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.card,
            surfaceContainerHigh = p.elevated,
            surfaceContainerHighest = p.chip
        )
    } else {
        darkColorScheme(
            primary = p.primary,
            onPrimary = onPrimary,
            primaryContainer = p.primary.onto(p.bg, 0.22f),
            onPrimaryContainer = p.text,
            inversePrimary = p.primary.onto(p.bg, 0.6f),
            secondary = p.accent,
            onSecondary = p.onAccent,
            secondaryContainer = p.accent.onto(p.bg, 0.22f),
            onSecondaryContainer = p.text,
            tertiary = p.info,
            onTertiary = contrastOn(p.info),
            tertiaryContainer = p.info.onto(p.bg, 0.22f),
            onTertiaryContainer = p.text,
            background = p.bg,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.chip,
            onSurfaceVariant = p.muted,
            surfaceTint = p.primary,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            error = p.danger,
            onError = onDanger,
            errorContainer = p.danger.onto(p.bg, 0.22f),
            onErrorContainer = p.danger,
            outline = p.border,
            outlineVariant = p.border.copy(alpha = 0.6f).compositeOver(p.bg),
            scrim = Color.Black,
            surfaceBright = p.elevated,
            surfaceDim = p.bg,
            surfaceContainerLowest = p.bg,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.card,
            surfaceContainerHigh = p.elevated,
            surfaceContainerHighest = p.chip
        )
    }
}

/** Cross-fades every colour token so switching themes never hard-cuts. */
@Composable
private fun SeriePalette.animatedColors(reduceMotion: Boolean): SeriePalette {
    // Reduce Motion (#183): theme switches land instantly, no cross-fade.
    val spec = motionSpecOrSnap(
        reduceMotion,
        tween<Color>(
            durationMillis = SerieeMotion.quick,
            easing = SerieeMotion.StandardEasing
        )
    )

    @Composable
    fun anim(target: Color): Color =
        animateColorAsState(targetValue = target, animationSpec = spec, label = "palette").value

    val aBg = anim(bg)
    val aCard = anim(card)
    val aSurface = anim(surface)
    val aElevated = anim(elevated)
    val aChip = anim(chip)
    val aBorder = anim(border)
    val aPrimary = anim(primary)
    val aAccent = anim(accent)
    val aAccentSoft = anim(accentSoft)
    val aText = anim(text)
    val aMuted = anim(muted)
    val aSuccess = anim(success)
    val aWarning = anim(warning)
    val aDanger = anim(danger)
    val aInfo = anim(info)
    val aReminder = anim(reminder)
    val aStar = anim(star)

    val animatedGradient = gradient?.let { colors ->
        colors.map { anim(it) }
    }

    return copy(
        bg = aBg,
        card = aCard,
        surface = aSurface,
        elevated = aElevated,
        chip = aChip,
        border = aBorder,
        primary = aPrimary,
        accent = aAccent,
        accentSoft = aAccentSoft,
        onAccent = when {
            isNeoBrutalist -> neoContrastOn(aAccent)
            isCyber -> cyberContrastOn(aAccent)
            else -> contrastOn(aAccent)
        },
        text = aText,
        muted = aMuted,
        success = aSuccess,
        warning = aWarning,
        danger = aDanger,
        info = aInfo,
        reminder = aReminder,
        star = aStar,
        gradient = animatedGradient
    )
}

private val FallbackPalette = ClassicDark

val LocalPalette = compositionLocalOf { FallbackPalette }

/** True while the system is in battery-saver mode; drives the smart theme. */
@Composable
fun rememberPowerSaveMode(): Boolean {
    val context = LocalContext.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    var saving by remember(powerManager) { mutableStateOf(powerManager?.isPowerSaveMode == true) }
    DisposableEffect(context, powerManager) {
        if (powerManager == null) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                saving = powerManager.isPowerSaveMode
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return saving
}

@Composable
fun SerieeTheme(
    mode: AppThemeMode,
    style: AppThemeStyle,
    customAccent: Color = SerieColors.Blue500,
    customBackgroundStart: Color = Color(0xFF1D4ED8),
    customBackgroundEnd: Color = Color(0xFF7C2A64),
    customGradient: Boolean = false,
    customGlass: Boolean = false,
    customHighContrast: Boolean = false,
    customExtras: CustomThemeExtras = CustomThemeExtras(),
    reduceTransparency: Boolean = false,
    reduceMotion: Boolean = false,
    batterySaverAmoled: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val powerSave = rememberPowerSaveMode()
    val isDark = when (mode) {
        AppThemeMode.System -> systemDark
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    }
    val effectiveStyle = if (batterySaverAmoled && powerSave && isDark && style == AppThemeStyle.Classic) {
        AppThemeStyle.Amoled
    } else {
        style
    }
    val dynamicScheme = rememberMaterialYouScheme(effectiveStyle == AppThemeStyle.MaterialYou, isDark)

    val target = resolvePalette(
        mode = mode,
        style = effectiveStyle,
        systemDark = systemDark,
        custom = CustomThemeColors(
            accent = customAccent,
            backgroundStart = customBackgroundStart,
            backgroundEnd = customBackgroundEnd,
            gradient = customGradient,
            glass = customGlass,
            highContrast = customHighContrast,
            extras = customExtras
        ),
        dynamicScheme = dynamicScheme,
        reduceTransparency = reduceTransparency
    )
    val p = target.animatedColors(reduceMotion)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            view.context.findActivity()?.window?.let { window ->
                runCatching {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = p.isLight
                    controller.isAppearanceLightNavigationBars = p.isLight
                }
            }
        }
    }

    // Square corners are driven by snapshot state so call sites never branch on the style.
    SideEffect {
        MetroState.active = target.isMetro
        CyberState.active = target.isCyber
    }

    // Keyed on the un-animated target so the glow colour is not rebuilt every frame of a cross-fade.
    val cyberType = if (target.isCyber) {
        remember(target.accent, target.cyberEffects, target.isLight) {
            cyberTypography(target.accent, glow = target.cyberEffects && !target.isLight)
        }
    } else null

    val neoScheme = if (p.isLight) NeoBrutalistLightColorScheme else NeoBrutalistDarkColorScheme
    val materialScheme = remember(p) { schemeFor(p) }
    // Reduce transparency hides the photo entirely: flattened surfaces over
    // a busy picture (worst at 0% dim) defeat the setting's purpose.
    val backdrop = remember(effectiveStyle, customExtras, reduceTransparency) {
        if (!reduceTransparency && effectiveStyle == AppThemeStyle.Custom && customExtras.hasImage) {
            ThemeBackdrop(customExtras.imagePath.orEmpty(), customExtras.imageDim, customExtras.imageBlur)
        } else null
    }
    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion,
        LocalPalette provides p,
        LocalThemeBackdrop provides backdrop,
        LocalNeoBrutalistColors provides neoScheme
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = when {
                p.isNeoBrutalist -> NeoBrutalistTypography
                p.isMetro -> MetroTypography
                cyberType != null -> cyberType
                else -> Typography()
            },
            shapes = when {
                p.isNeoBrutalist -> NeoBrutalistShapes
                p.isMetro -> MetroShapes
                p.isCyber -> CyberShapes
                else -> Shapes()
            },
            content = content
        )
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}

fun Configuration.primaryLocale(): Locale =
    if (!locales.isEmpty) locales[0] else Locale.getDefault()
