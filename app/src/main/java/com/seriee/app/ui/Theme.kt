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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.clampThemeAlpha
import com.seriee.app.data.minAlphaForExtra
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
 * [accent] mirrors [primary] for most built-in styles so the wordmark, badges,
 * selection tints and gradients stay in sync. They diverge where a style needs
 * two fills (Liquid, Neo-Brutalism, Custom).
 *
 * Fill and foreground are separate tokens on purpose: [primary] / [accent] and
 * the signal colours stay as bright as the style wants them for fills, while
 * the derived `*Foreground` tokens are the same hues adjusted until they clear
 * WCAG AA (4.5:1) as text/icons on this palette's backgrounds and surfaces.
 * [onPrimary] / [onAccent] are the text colours for the two fills.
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
    val reduceTransparency: Boolean = false,
    /** Custom high-contrast treatment: surfaces and popups stay opaque. */
    val highContrast: Boolean = false,
    /** A validated custom backdrop photo sits behind this palette. */
    val hasBackdropPhoto: Boolean = false,
    /** Effective scrim alpha over the backdrop photo (floor applied). */
    val backdropDim: Float = 0f
) {
    // Derived tokens are computed lazily once per palette instance and then
    // cached in the delegate: accessibleForeground() runs a 24-step binary
    // search over every foreground background, and these tokens are read per
    // card/chip (200+ call sites), so recomputing on every read was pure
    // waste. The values are pure functions of the constructor colours, so
    // copy() — which builds a fresh instance with fresh delegates — is the
    // invalidation: a copied palette can never serve a stale derived colour.
    // PUBLICATION mode is enough because racing threads compute the identical
    // value; palettes are also read off the main thread (widget rendering).

    /** Text/icon colour readable on the [primary] fill (WCAG AA). */
    private val onPrimaryCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) { fillTextOn(primary) }
    val onPrimary: Color get() = derivedTokenSource?.onPrimary ?: onPrimaryCache

    /** Text/icon colour readable on the [accent] fill (WCAG AA). */
    private val onAccentCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) { fillTextOn(accent) }
    val onAccent: Color get() = derivedTokenSource?.onAccent ?: onAccentCache

    /** Single text colour for a primary-to-accent gradient fill. */
    private val onPrimaryAccentCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        contrastOnAll(listOf(primary, accent), fillTextCandidates())
    }
    val onPrimaryAccent: Color get() = derivedTokenSource?.onPrimaryAccent ?: onPrimaryAccentCache

    /**
     * Gradient stops adjusted just enough that [onPrimaryAccent] clears AA on
     * both ends. Solid fills keep using [primary] / [accent] unchanged.
     */
    private val primaryGradientFillCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(primary, listOf(onPrimaryAccent))
    }
    val primaryGradientFill: Color get() = derivedTokenSource?.primaryGradientFill ?: primaryGradientFillCache
    private val accentGradientFillCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(accent, listOf(onPrimaryAccent))
    }
    val accentGradientFill: Color get() = derivedTokenSource?.accentGradientFill ?: accentGradientFillCache

    // Foreground (text/icon) variants of the fill hues, AA on palette surfaces.
    private val primaryForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(primary, foregroundBackgrounds())
    }
    val primaryForeground: Color get() = derivedTokenSource?.primaryForeground ?: primaryForegroundCache
    private val accentForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(accent, foregroundBackgrounds())
    }
    val accentForeground: Color get() = derivedTokenSource?.accentForeground ?: accentForegroundCache
    private val successForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(success, foregroundBackgrounds())
    }
    val successForeground: Color get() = derivedTokenSource?.successForeground ?: successForegroundCache
    private val warningForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(warning, foregroundBackgrounds())
    }
    val warningForeground: Color get() = derivedTokenSource?.warningForeground ?: warningForegroundCache
    private val dangerForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(danger, foregroundBackgrounds())
    }
    val dangerForeground: Color get() = derivedTokenSource?.dangerForeground ?: dangerForegroundCache
    private val infoForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(info, foregroundBackgrounds())
    }
    val infoForeground: Color get() = derivedTokenSource?.infoForeground ?: infoForegroundCache
    private val reminderForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(reminder, foregroundBackgrounds())
    }
    val reminderForeground: Color get() = derivedTokenSource?.reminderForeground ?: reminderForegroundCache
    private val starForegroundCache: Color by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accessibleForeground(star, foregroundBackgrounds())
    }
    val starForeground: Color get() = derivedTokenSource?.starForeground ?: starForegroundCache

    private fun fillTextCandidates(): List<Color> = when {
        isCyber -> listOf(CyberColors.Void, Color.White)
        else -> listOf(Color.Black, Color.White)
    }

    private fun fillTextOn(fill: Color): Color = contrastOnAll(listOf(fill), fillTextCandidates())

    /**
     * Every opaque background text can sit on in this palette: the gradient
     * stops (or [bg]) plus each surface composited over those stops, so
     * translucent glass surfaces are judged by what actually shows through.
     */
    // Built once per instance: every *Foreground derivation and every
    // foregroundOnTint() call walks this list, and rebuilding it (surface x
    // stop composites + distinct) per read multiplied the binary-search cost.
    private val cachedForegroundBackgrounds: List<Color> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        computeForegroundBackgrounds()
    }

    internal fun foregroundBackgrounds(): List<Color> =
        derivedTokenSource?.foregroundBackgrounds() ?: cachedForegroundBackgrounds

    private fun computeForegroundBackgrounds(): List<Color> {
        val stops = gradient?.takeIf { it.isNotEmpty() } ?: listOf(bg)
        // A translucent chip over a bright gradient stop cannot share one AA
        // foreground colour with the dark stop; including it would wash every
        // foreground token out to a maximin compromise. Opaque chips (and
        // chips without a gradient behind them) are included as usual.
        val surfaces = listOf(card, surface, elevated) +
            if (gradient == null || chip.alpha >= 0.999f) listOf(chip) else emptyList()
        // With a backdrop photo, text can sit over any photo region, not
        // just the palette stops. Judge foregrounds against the scrimmed
        // extremes of the photo (pure black / pure white under the
        // effective scrim) and surfaces composited over those extremes.
        // The scrim floor in effectiveBackdropDim bounds that span so the
        // derivation stays a usable maximin instead of washing out.
        val photoStops = if (hasBackdropPhoto) {
            val scrim = if (isLight) Color.White else Color.Black
            listOf(Color.Black, Color.White).map { extreme ->
                scrim.copy(alpha = backdropDim.coerceIn(0f, 0.85f)).compositeOver(extreme)
            }
        } else {
            emptyList()
        }
        val allStops = stops + photoStops
        return (allStops + surfaces.flatMap { surfaceColor ->
            allStops.map { stop -> surfaceColor.compositeOver(stop) }
        }).map { it.copy(alpha = 1f) }.distinct()
    }

    // foregroundOnTint() is called per badge/chip (twice per status badge),
    // always with one of a handful of (colour, alpha) pairs, so memoise per
    // instance. The cap keeps a pathological caller passing arbitrary colours
    // from growing the map without bound; past it we just compute directly.
    private val foregroundOnTintCache: HashMap<Pair<Color, Float>, Color> by
        lazy(LazyThreadSafetyMode.PUBLICATION) { HashMap() }

    /** AA foreground variant of [color] for text/icons on a tint of itself. */
    internal fun foregroundOnTint(color: Color, alpha: Float): Color {
        derivedTokenSource?.let { return it.foregroundOnTint(color, alpha) }
        val key = color to alpha
        synchronized(foregroundOnTintCache) {
            foregroundOnTintCache[key]?.let { return it }
        }
        val result = accessibleForeground(
            color,
            foregroundBackgrounds().map { background ->
                color.copy(alpha = alpha).compositeOver(background)
            }
        )
        synchronized(foregroundOnTintCache) {
            if (foregroundOnTintCache.size < 64) foregroundOnTintCache[key] = result
        }
        return result
    }

    /**
     * During a colour cross-fade, derived tokens are served from the
     * target palette instead of being re-derived (24-step binary search
     * over every background) for every animation frame (hunt4-I). The
     * frame colours themselves still lerp; only the AA text adjustments
     * snap to the target's, which is imperceptible over 340 ms.
     */
    internal var derivedTokenSource: SeriePalette? = null

    internal fun animatedCopy(
        bg: Color, card: Color, surface: Color, elevated: Color,
        chip: Color, border: Color, primary: Color, accent: Color,
        accentSoft: Color, text: Color, muted: Color, success: Color,
        warning: Color, danger: Color, info: Color, reminder: Color,
        star: Color, gradient: List<Color>?
    ): SeriePalette = copy(
        bg = bg, card = card, surface = surface, elevated = elevated,
        chip = chip, border = border, primary = primary, accent = accent,
        accentSoft = accentSoft, text = text, muted = muted,
        success = success, warning = warning, danger = danger,
        info = info, reminder = reminder, star = star, gradient = gradient
    ).also { it.derivedTokenSource = this }
}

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
    muted = Color(0xFF52627A),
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
    // Chip wash stays thin (hunt5): at the old 0x38 alpha, text/muted on a
    // chip over the bright gradient stops fell to 3.16/2.12:1.
    chip = Color(0x1FFFFFFF),
    border = Color(0x59FFFFFF),
    primary = Color(0xFF2F6BEE),
    accent = Color(0xFF2FB9EC),
    text = Color(0xFFF8FAFF),
    muted = Color(0xFFE2EDFC),
    success = Color(0xFF30D158),
    warning = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    info = Color(0xFF64D2FF),
    reminder = Color(0xFFFF9F0A),
    star = Color(0xFFFFD60A),
    isLight = false,
    // Stops darkened (hunt5) so muted clears AA on every stop (worst
    // 6.26:1, was 3.07:1 on the old teal) and text/muted clear AA on a
    // chip composited over any stop (worst 5.30/4.68:1).
    gradient = listOf(Color(0xFF1A44AA), Color(0xFF070D1D), Color(0xFF0A5D75), Color(0xFF85259A)),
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
    success = Color(0xFF047857),
    warning = Color(0xFF92400E),
    danger = Color(0xFFB91C1C),
    info = Color(0xFF0369A1),
    reminder = Color(0xFFC2410C),
    star = Color(0xFF92400E),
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
    // Cream, not black: the hard outline must stay visible on dark surfaces.
    border = NeoBrutalistColors.Cream,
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
        reduceTransparency = true,
        hasBackdropPhoto = false,
        backdropDim = 0f
    )
}

/**
 * Container colour for popup windows (Look & Feel, dropdown fields) that
 * float over arbitrary content with no blur/dim behind them.
 *
 * Whenever the candidate surface is translucent — glass, or a custom
 * backdrop photo multiplying surface alpha down (glass or not) — it gets
 * an alpha floor composited over [SeriePalette.bg]: at minimum photo
 * surface opacity `surface` drops to ~0.35 alpha, which left menu text
 * floating over the photo or poster grid underneath. High contrast is
 * never translucent: its popup is the opaque elevated token. Solid
 * surfaces (including Reduce Transparency, which composites them) are
 * returned exactly as before. The overflow menu has a real blur/dim
 * backdrop and uses [overflowContainerColor] instead.
 */
fun SeriePalette.popupContainerColor(): Color {
    if (highContrast) return elevated.copy(alpha = 1f)
    val candidate = if (isGlass) elevated else surface
    if (!isGlass && candidate.alpha >= 0.92f) return candidate
    return candidate.copy(alpha = maxOf(candidate.alpha, 0.92f)).compositeOver(bg.copy(alpha = 1f))
}

/**
 * Container colour for the overflow menu, whose window carries a real
 * blur/dim backdrop. A spec that asks for a translucent card
 * ([cardAlpha] < 1, the glass treatment) keeps that translucency over
 * the blurred backdrop. A spec that asks for an opaque card must not
 * inherit a low alpha the backdrop photo baked into the surface token,
 * so it gets the same floor/composite as [popupContainerColor]; high
 * contrast is fully opaque.
 */
internal fun SeriePalette.overflowContainerColor(cardAlpha: Float): Color {
    if (highContrast) return elevated.copy(alpha = 1f)
    val candidate = if (isGlass) elevated else surface
    if (cardAlpha < 1f) return candidate.copy(alpha = cardAlpha)
    if (candidate.alpha >= 0.92f) return candidate
    return candidate.copy(alpha = 0.92f).compositeOver(bg.copy(alpha = 1f))
}

/**
 * Scrim alpha actually painted over a backdrop photo. The user's dim is
 * honoured, but a floor rises as surface opacity falls: at minimum
 * opacity with dim 0, text on near-clear cards over a bright photo
 * region cannot be rescued by foreground derivation alone, so the photo
 * itself is scrimmed enough to bound the worst case.
 */
internal fun effectiveBackdropDim(dim: Float, surfaceOpacity: Float): Float {
    val floor = (1f - surfaceOpacity.coerceIn(0.25f, 1f)) * 0.5f
    return maxOf(dim.coerceIn(0f, 0.85f), floor)
}

/** WCAG contrast ratio between two opaque colours (1..21). */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    val lighter = maxOf(la, lb)
    val darker = minOf(la, lb)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/**
 * The candidate with the best worst-case contrast across [backgrounds].
 * Picking by computed ratio (not a luminance threshold) is what keeps
 * mid-luminance fills readable: the black/white crossover sits near
 * luminance 0.18, far below the old 0.55 threshold that put white text on
 * bright cyan/lime/amber fills at ~2:1. Pure black vs white also guarantees
 * at least ~4.58:1 on any single fill.
 */
internal fun contrastOnAll(backgrounds: List<Color>, candidates: List<Color>): Color =
    candidates.maxByOrNull { candidate ->
        backgrounds.minOfOrNull { background -> contrastRatio(candidate, background) } ?: 0f
    } ?: Color.White

/** WCAG AA text colour for a filled surface: black or white, whichever wins. */
fun contrastOn(background: Color): Color =
    contrastOnAll(listOf(background), listOf(Color.Black, Color.White))

/** Neo-Brutalist contrast: black on the bright pop fills, white only if it wins. */
fun neoContrastOn(background: Color): Color = contrastOn(background)

/**
 * [color] adjusted toward black or white by the smallest amount that clears
 * [minRatio] against every background in [backgrounds] — the foreground
 * variant of a fill hue. Returns [color] unchanged when it already passes.
 * When no adjustment can pass everywhere (backgrounds spanning near-black to
 * near-white, e.g. an extreme custom gradient), returns the adjustment with
 * the best worst-case ratio instead of pretending otherwise.
 */
internal fun accessibleForeground(
    color: Color,
    backgrounds: List<Color>,
    minRatio: Float = 4.5f
): Color {
    val opaqueColor = color.copy(alpha = 1f)
    val opaqueBackgrounds = backgrounds.map { it.copy(alpha = 1f) }
    if (opaqueBackgrounds.isEmpty()) return opaqueColor

    fun worstRatio(candidate: Color): Float =
        opaqueBackgrounds.minOf { background -> contrastRatio(candidate, background) }

    if (worstRatio(opaqueColor) >= minRatio) return opaqueColor

    // Binary-search the smallest blend toward each endpoint that passes.
    fun search(endpoint: Color): Pair<Float, Color>? {
        if (worstRatio(endpoint) < minRatio) return null
        var low = 0f
        var high = 1f
        repeat(24) {
            val mid = (low + high) / 2f
            if (worstRatio(lerp(opaqueColor, endpoint, mid)) >= minRatio) {
                high = mid
            } else {
                low = mid
            }
        }
        return high to lerp(opaqueColor, endpoint, high)
    }

    val darkened = search(Color.Black)
    val lightened = search(Color.White)
    return when {
        darkened != null && lightened != null ->
            if (darkened.first <= lightened.first) darkened.second else lightened.second
        darkened != null -> darkened.second
        lightened != null -> lightened.second
        else -> {
            // Impossible span: keep the best worst-case adjustment.
            var best = opaqueColor
            var bestRatio = worstRatio(opaqueColor)
            for (endpoint in listOf(Color.Black, Color.White)) {
                for (step in 1..100) {
                    val candidate = lerp(opaqueColor, endpoint, step / 100f)
                    val ratio = worstRatio(candidate)
                    if (ratio > bestRatio) {
                        best = candidate
                        bestRatio = ratio
                    }
                }
            }
            best
        }
    }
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
    // Alpha guard at apply time too (#326): overrides can also arrive from
    // Studio edits or old prefs, not only from a parsed theme code. Text is
    // forced opaque; card/surface/signals keep a 50% floor (photo opacity
    // below may still thin surfaces deliberately). Borders stay exempt.
    fun color(key: String, v: Long?): Color? =
        v?.let { Color(clampThemeAlpha(it, minAlphaForExtra(key)).toInt()) }
    color("text", x.text)?.let { p = p.copy(text = it) }
    color("muted", x.muted)?.let { p = p.copy(muted = it) }
    color("border", x.border)?.let { p = p.copy(border = it) }
    color("success", x.success)?.let { p = p.copy(success = it) }
    color("warning", x.warning)?.let { p = p.copy(warning = it) }
    color("danger", x.danger)?.let { p = p.copy(danger = it) }
    color("info", x.info)?.let { p = p.copy(info = it) }
    color("reminder", x.reminder)?.let { p = p.copy(reminder = it) }
    color("star", x.star)?.let { p = p.copy(star = it) }
    color("card", x.card)?.let { p = p.copy(card = it) }
    color("surface", x.surface)?.let { surface ->
        p = p.copy(
            surface = surface,
            elevated = surface,
            chip = p.text.copy(alpha = 0.08f).compositeOver(surface)
        )
    }
    return applyBackdropExtras(p, x)
}

/**
 * Layers the custom background photo treatment (translucent surfaces,
 * readability scrim, re-judged text) on any theme's palette. The photo
 * itself is painted from LocalThemeBackdrop; this only makes surfaces
 * let it show through. Used for every style, not only Custom.
 */
internal fun applyBackdropExtras(base: SeriePalette, x: CustomThemeExtras): SeriePalette {
    var p = base
    if (x.hasImage) {
        // Let the picture show through every card without touching the hues.
        // High contrast is the exception: its surfaces stay opaque so the
        // photo can never undermine the treatment (the photo still shows
        // in the background gaps, under the scrim).
        val o = x.surfaceOpacity.coerceIn(0.25f, 1f)
        p = if (p.highContrast) {
            p.copy(
                hasBackdropPhoto = true,
                backdropDim = effectiveBackdropDim(x.imageDim, o)
            )
        } else {
            p.copy(
                card = p.card.copy(alpha = p.card.alpha * o),
                surface = p.surface.copy(alpha = p.surface.alpha * (o + 0.1f).coerceAtMost(1f)),
                elevated = p.elevated.copy(alpha = p.elevated.alpha * (o + 0.18f).coerceAtMost(1f)),
                chip = p.chip.copy(alpha = p.chip.alpha * o),
                hasBackdropPhoto = true,
                backdropDim = effectiveBackdropDim(x.imageDim, o)
            )
        }
        // Auto text/muted were derived against palette stops only; re-judge
        // them against the scrimmed photo extremes now in the palette.
        // Explicit user overrides are left exactly as chosen.
        if (x.text == null || x.muted == null) {
            val backgrounds = p.foregroundBackgrounds()
            p = p.copy(
                text = if (x.text == null) accessibleForeground(p.text, backgrounds) else p.text,
                muted = if (x.muted == null) accessibleForeground(p.muted, backgrounds) else p.muted
            )
        }
    }
    return p
}

private fun baseCustomPalette(custom: CustomThemeColors): SeriePalette {
    // Background and accent are opaque tokens (#326): whatever alpha a
    // code, backup or picker edit carried is dropped here, so the window
    // background and accent fills can never go invisible.
    val bg = custom.backgroundStart.copy(alpha = 1f)
    val accent = custom.accent.copy(alpha = 1f)
    val gradient = if (custom.gradient) {
        listOf(bg, custom.backgroundEnd.copy(alpha = 1f))
    } else null
    val stops = gradient ?: listOf(bg)

    // Classify by which text treatment actually reads better across BOTH
    // gradient stops, not by a luminance threshold on the first stop: a
    // saturated mid-luminance background (#22C55E, #F59E0B) has low luminance
    // yet needs dark text (white manages only ~2:1 there, black ~9:1).
    val darkText = Color(0xFF0F172A)
    val lightText = Color(0xFFF2F6FC)
    fun worstRatio(candidate: Color, backgrounds: List<Color>): Float =
        backgrounds.minOf { background -> contrastRatio(candidate, background) }
    val light = worstRatio(darkText, stops) >= worstRatio(lightText, stops)

    // Every background text can sit on: both stops, plus each surface
    // composited over both stops (glass surfaces let the gradient through).
    fun effectiveBackgrounds(surfaces: List<Color>): List<Color> =
        (stops + surfaces.flatMap { surfaceColor ->
            stops.map { stop -> surfaceColor.compositeOver(stop) }
        }).map { it.copy(alpha = 1f) }.distinct()

    // High contrast borrows the Neo-Brutalist tokens, keeping the user's
    // accent and background so it still feels like their own theme.
    if (custom.highContrast) {
        val neo = if (light) NeoBrutalistLight else NeoBrutalistDark
        val card = if (light) NeoBrutalistColors.PureWhite else NeoBrutalistColors.DarkSurface
        val elevated = if (light) NeoBrutalistColors.OffWhite else NeoBrutalistColors.DarkElevated
        val backgrounds = effectiveBackgrounds(listOf(card, elevated))
        val text = accessibleForeground(
            contrastOnAll(backgrounds, listOf(NeoBrutalistColors.Black, NeoBrutalistColors.Cream)),
            backgrounds
        )
        val muted = accessibleForeground(
            if (light) NeoBrutalistColors.LightMuted else NeoBrutalistColors.DarkMuted,
            backgrounds
        )
        return neo.copy(
            bg = bg,
            card = card,
            surface = card,
            elevated = elevated,
            chip = elevated,
            // Cream outline on the dark treatment, black on the light one.
            border = if (light) NeoBrutalistColors.Black else NeoBrutalistColors.Cream,
            primary = accent,
            accent = accent,
            accentSoft = accent,
            text = text,
            muted = muted,
            gradient = gradient,
            highContrast = true
        )
    }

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

    // Derive text/muted from the actual stops and surfaces instead of fixed
    // slate tokens: the shipped defaults had muted at ~2.61:1 on the default
    // blue background, and saturated backgrounds flipped the wrong way.
    val backgrounds = effectiveBackgrounds(listOf(card, surface, elevated, chip))
    val text = accessibleForeground(contrastOnAll(backgrounds, listOf(darkText, lightText)), backgrounds)
    val muted = accessibleForeground(
        if (light) Color(0xFF52627A) else Color(0xFF94A3B8),
        backgrounds
    )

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
        success = if (light) Color(0xFF047857) else Color(0xFF34D399),
        warning = if (light) Color(0xFF92400E) else Color(0xFFFBBF24),
        danger = if (light) Color(0xFFB91C1C) else Color(0xFFF87171),
        info = accent,
        reminder = if (light) Color(0xFFC2410C) else Color(0xFFFB923C),
        star = if (light) Color(0xFF92400E) else Color(0xFFFBBF24),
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
    // Custom background photo applies to every theme (Egi, 2026-12-20):
    // Custom already layered it in customPalette, other styles get the
    // backdrop treatment here without their token overrides.
    val withBackdrop = if (style == AppThemeStyle.Custom) {
        resolved
    } else {
        applyBackdropExtras(resolved, custom.extras)
    }
    return if (reduceTransparency) withBackdrop.opaque() else withBackdrop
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
    val context = LocalContext.current
    // Wallpaper changes while the app lives (hunt5): the scheme was only
    // remembered per (context, dark), so a new wallpaper kept the old
    // colours until a dark toggle or restart. Bump a tick on the system
    // wallpaper broadcast and re-derive.
    var wallpaperTick by remember { mutableStateOf(0) }
    DisposableEffect(context, enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                wallpaperTick++
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_WALLPAPER_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return remember(context, dark, wallpaperTick) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
}

/**
 * Which dynamic scheme a Material You swatch half must use (#327): the
 * System swatch shows a light/dark split, so each half needs its own
 * scheme instead of whichever matches the current system state.
 */
internal fun <T> materialYouSchemeForMode(
    mode: AppThemeMode,
    systemDark: Boolean,
    lightScheme: T?,
    darkScheme: T?
): T? = when (mode) {
    AppThemeMode.Light -> lightScheme
    AppThemeMode.Dark -> darkScheme
    AppThemeMode.System -> if (systemDark) darkScheme else lightScheme
}

// ------------------------------------------------------------- Material theme

private fun Color.onto(base: Color, alpha: Float): Color =
    copy(alpha = alpha).compositeOver(base)

/**
 * Complete Material 3 scheme so stock components never fall back to purple.
 *
 * Material's primary/secondary/tertiary/error tokens are dual-use: filled
 * buttons paint them as backgrounds while text buttons, sliders and icons
 * paint them as foregrounds. They therefore take the palette's AA
 * `*Foreground` variants; the bright fill hues live in the container tokens
 * (and in the palette itself for custom UI), so theme identity is preserved
 * where a colour is only ever a fill.
 */
internal fun schemeFor(p: SeriePalette): ColorScheme {
    if (p.isMetro) return metroColorScheme(p)
    if (p.isCyber) return cyberColorScheme(p)
    if (p.isNeoBrutalist) return neoColorScheme(p)
    val inverseSurface = if (p.isLight) Color(0xFF0F172A) else Color(0xFFF2F6FC)
    val containerBase = if (p.isLight) p.surface else p.bg
    val containerAlpha = if (p.isLight) 0.14f else 0.22f
    val scheme = if (p.isLight) lightColorScheme() else darkColorScheme()
    return scheme.copy(
        primary = p.primaryForeground,
        onPrimary = contrastOn(p.primaryForeground),
        primaryContainer = p.primary.onto(containerBase, containerAlpha),
        onPrimaryContainer = p.text,
        inversePrimary = accessibleForeground(p.primary, listOf(inverseSurface)),
        secondary = p.accentForeground,
        onSecondary = contrastOn(p.accentForeground),
        secondaryContainer = p.accent.onto(containerBase, containerAlpha),
        onSecondaryContainer = p.text,
        tertiary = p.infoForeground,
        onTertiary = contrastOn(p.infoForeground),
        tertiaryContainer = p.info.onto(containerBase, containerAlpha),
        onTertiaryContainer = p.text,
        background = p.bg,
        onBackground = p.text,
        surface = p.surface,
        onSurface = p.text,
        surfaceVariant = p.chip,
        onSurfaceVariant = p.muted,
        surfaceTint = p.primary,
        inverseSurface = inverseSurface,
        inverseOnSurface = contrastOn(inverseSurface),
        error = p.dangerForeground,
        onError = contrastOn(p.dangerForeground),
        errorContainer = p.danger.onto(containerBase, containerAlpha),
        onErrorContainer = p.dangerForeground,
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

/**
 * Cross-fades every colour token so switching themes never hard-cuts.
 * All tokens (gradient stops and the accent-derived primary/accent
 * included) share the one [ThemeTransition] spec, in lock-step with the
 * snapshot cross-fade in [ThemeSnapshotCrossfade] that covers the parts
 * which cannot lerp (shapes, type, backdrop structure).
 */
@Composable
private fun SeriePalette.animatedColors(reduceMotion: Boolean): SeriePalette {
    // Reduce Motion (#183): theme switches land instantly, no cross-fade.
    val spec = motionSpecOrSnap(
        reduceMotion,
        tween<Color>(
            durationMillis = ThemeTransition.DURATION_MS,
            easing = ThemeTransition.Easing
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

    // Fixed slot count (hunt4-I): anim() calls must not appear/disappear
    // when a gradient turns on/off or changes stop count, or Compose
    // reuses animation state for the wrong stop. Four slots cover every
    // built-in gradient; missing stops animate from bg, extra stops
    // (none today) snap.
    val stops = gradient.orEmpty()
    val g0 = anim(stops.getOrElse(0) { bg })
    val g1 = anim(stops.getOrElse(1) { stops.lastOrNull() ?: bg })
    val g2 = anim(stops.getOrElse(2) { stops.lastOrNull() ?: bg })
    val g3 = anim(stops.getOrElse(3) { stops.lastOrNull() ?: bg })
    val animatedGradient = gradient?.let { colors ->
        listOf(g0, g1, g2, g3).take(colors.size) +
            colors.drop(4)
    }

    // Settled: hand back the target itself so derived-token caches and
    // palette identity survive steady-state recompositions.
    if (aBg == bg && aCard == card && aSurface == surface &&
        aElevated == elevated && aChip == chip && aBorder == border &&
        aPrimary == primary && aAccent == accent &&
        aAccentSoft == accentSoft && aText == text && aMuted == muted &&
        aSuccess == success && aWarning == warning && aDanger == danger &&
        aInfo == info && aReminder == reminder && aStar == star &&
        animatedGradient == gradient
    ) {
        return this
    }

    return animatedCopy(
        bg = aBg,
        card = aCard,
        surface = aSurface,
        elevated = aElevated,
        chip = aChip,
        border = aBorder,
        primary = aPrimary,
        accent = aAccent,
        accentSoft = aAccentSoft,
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

/**
 * Display-size (uiScale) density for dialog/sheet windows (hunt5).
 *
 * MainActivity scales [LocalDensity] for the activity composition, but a
 * Dialog/ModalBottomSheet window's AndroidComposeView provides its own
 * window density, overriding the scaled one — so dialogs rendered at
 * 100% while the shell sat at the user's 85–125%. MainActivity publishes
 * the scaled density here (same singleton pattern as the accent colours)
 * and dialog content wraps itself in [ProvideUiScaleDensity] to match
 * the shell. Popup windows (DropdownMenu) keep capturing and
 * re-providing the density at their call sites, as before.
 */
object UiScaleDensity {
    var current by mutableStateOf<Density?>(null)
}

@Composable
fun ProvideUiScaleDensity(content: @Composable () -> Unit) {
    val scaled = UiScaleDensity.current
    if (scaled == null) {
        content()
    } else {
        CompositionLocalProvider(LocalDensity provides scaled) { content() }
    }
}

/**
 * The style actually rendered: battery-saver AMOLED only ever replaces
 * Classic in dark mode (every other style/mode is inert — the settings copy
 * says so and the switch is disabled there). Shared by the app theme and
 * the home-screen widgets so both mirror the same effective palette (#325).
 */
internal fun effectiveThemeStyle(
    style: AppThemeStyle,
    dark: Boolean,
    batterySaverAmoled: Boolean,
    powerSave: Boolean
): AppThemeStyle =
    if (batterySaverAmoled && powerSave && dark && style == AppThemeStyle.Classic) {
        AppThemeStyle.Amoled
    } else {
        style
    }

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
    dataSaver: Boolean = false,
    batterySaverAmoled: Boolean = false,
    /**
     * Poster-following accent (#458): when non-null (opt-in toggle on and
     * a title detail open), primary/accent take this poster colour. The
     * transition key ignores colours, so opening/closing a detail is a
     * colour-only change: animatedColors cross-fades it, and Reduce
     * Motion snaps it, exactly like a custom-accent tweak.
     */
    posterAccent: Color? = null,
    /**
     * Snapshot cross-fade on theme change. The caller disables it while
     * the app is locked or the library has not loaded, so a frozen frame
     * of library content can never sit above the lock gate. Reduce Motion
     * disables it regardless.
     */
    themeTransitionEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val powerSave = rememberPowerSaveMode()
    val isDark = when (mode) {
        AppThemeMode.System -> systemDark
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    }
    val effectiveStyle = effectiveThemeStyle(style, isDark, batterySaverAmoled, powerSave)
    val dynamicScheme = rememberMaterialYouScheme(effectiveStyle == AppThemeStyle.MaterialYou, isDark)

    val target = applyPosterAccent(resolvePalette(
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
    ), posterAccent)
    // Reduce transparency hides the photo entirely: flattened surfaces over
    // a busy picture (worst at 0% dim) defeat the setting's purpose.
    val pendingBackdrop = remember(effectiveStyle, customExtras, reduceTransparency) {
        if (!reduceTransparency && customExtras.hasImage) {
            ThemeBackdrop(
                customExtras.imagePath.orEmpty(),
                effectiveBackdropDim(customExtras.imageDim, customExtras.surfaceOpacity),
                customExtras.imageBlur
            )
        } else null
    }
    // File identity, not just path: swapping the photo at the same path
    // (restore, re-import) is a structural change too.
    val backdropIdentity = remember(pendingBackdrop?.path, customExtras) {
        pendingBackdrop?.path?.let { path ->
            val file = java.io.File(path)
            "$path|${file.length()}|${file.lastModified()}"
        }
    }
    val pendingKey = themeTransitionKey(
        style = effectiveStyle,
        mode = mode,
        isDark = isDark,
        palette = target,
        backdropPath = pendingBackdrop?.path,
        customGradient = effectiveStyle == AppThemeStyle.Custom && customGradient,
        highContrast = effectiveStyle == AppThemeStyle.Custom && customHighContrast,
        backdropDim = pendingBackdrop?.dim,
        backdropBlur = pendingBackdrop?.blurDp,
        backdropOpacity = if (pendingBackdrop != null) customExtras.surfaceOpacity else null,
        backdropIdentity = backdropIdentity
    )
    val transitionEnabled = themeTransitionEnabled && !reduceMotion

    // On-demand snapshot capture: a structural change holds the outgoing
    // resolved theme applied for two frames while the crossfade host
    // records that frame, then the pending theme applies and the frozen
    // snapshot fades above it. Outside that window nothing is recorded,
    // so scrolling never pays for the transition. Colour-only tweaks and
    // disabled transitions (Reduce Motion, locked, not loaded) apply
    // immediately, exactly as before.
    var applied by remember {
        mutableStateOf(AppliedTheme(target, pendingBackdrop, pendingKey))
    }
    val capturing = shouldCaptureThemeFrame(transitionEnabled, applied.key, pendingKey)
    val effective = if (capturing) applied else AppliedTheme(target, pendingBackdrop, pendingKey)
    // Keep the applied snapshot fresh on every immediate application, so
    // the next capture window holds the frame actually on screen.
    SideEffect { if (!capturing && applied != effective) applied = effective }
    LaunchedEffect(capturing, pendingKey) {
        if (capturing) {
            // Two frame clocks guarantee at least one presented frame was
            // recorded before the new theme applies, regardless of where
            // in the frame this effect started.
            withFrameNanos { }
            withFrameNanos { }
            applied = AppliedTheme(target, pendingBackdrop, pendingKey)
        }
    }

    // Metro/Cyber tiles and glows read their accent singletons, not the
    // palette, so the poster accent must reach them too (hunt4-I).
    SideEffect {
        MetroColors.setPosterOverride(
            if (effectiveStyle == AppThemeStyle.Metro) posterAccent else null
        )
        CyberColors.setPosterOverride(
            if (effectiveStyle == AppThemeStyle.Cyber) posterAccent else null
        )
    }

    val p = effective.palette.animatedColors(reduceMotion)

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
        MetroState.active = effective.palette.isMetro
        CyberState.active = effective.palette.isCyber
        NeoState.active = effective.palette.isNeoBrutalist
    }

    // Keyed on the un-animated target so the glow colour is not rebuilt every frame of a cross-fade.
    val cyberType = if (effective.palette.isCyber) {
        remember(effective.palette.accent, effective.palette.cyberEffects, effective.palette.isLight) {
            cyberTypography(
                effective.palette.accent,
                glow = effective.palette.cyberEffects && !effective.palette.isLight
            )
        }
    } else null

    val neoScheme = if (p.isLight) NeoBrutalistLightColorScheme else NeoBrutalistDarkColorScheme
    val materialScheme = remember(p) { schemeFor(p) }
    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion,
        LocalDataSaver provides dataSaver,
        LocalPalette provides p,
        LocalThemeBackdrop provides effective.backdrop,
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
            }
        ) {
            ThemeSnapshotCrossfade(
                transitionKey = effective.key,
                captureFrame = capturing,
                enabled = transitionEnabled,
                content = content
            )
        }
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}

fun Configuration.primaryLocale(): Locale =
    if (!locales.isEmpty) locales[0] else Locale.getDefault()
