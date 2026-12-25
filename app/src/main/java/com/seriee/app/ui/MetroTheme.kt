package com.seriee.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CircleShape as FoundationCircleShape
import androidx.compose.foundation.shape.RoundedCornerShape as FoundationRoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/*
 * Metro: the flat, typographic "Windows Phone" look.
 *
 * What makes it different from every other style, and where it is implemented:
 *  - Colour: pure black or white canvas, solid tiles, one of twenty accents
 *    ([MetroAccent]); no gradients, glass, borders or shadows (palette in Theme.kt).
 *  - Shape: everything is square. Rather than branching at 300 call sites, the
 *    shape constructors below shadow the Compose ones for the whole ui package.
 *  - Type: light, airy Segoe-like text; every bold weight collapses to a single
 *    medium weight ([MetroFontFamily]).
 *  - Motion: tiles tilt toward the finger ([metroTilt]) and pages swing in like
 *    a turnstile ([metroTurnstile]); kept subtle so full-screen pagers do not
 *    drop frames. Do not lowercase user strings here — casing belongs to copy,
 *    not to theme code.
 */

// ------------------------------------------------------------------ accents

/** The twenty accent colours of the original Metro palette. */
enum class MetroAccent(val color: Color) {
    Lime(Color(0xFFA4C400)),
    Green(Color(0xFF60A917)),
    Emerald(Color(0xFF008A00)),
    Teal(Color(0xFF00ABA9)),
    Cyan(Color(0xFF1BA1E2)),
    Cobalt(Color(0xFF0050EF)),
    Indigo(Color(0xFF6A00FF)),
    Violet(Color(0xFFAA00FF)),
    Pink(Color(0xFFF472D0)),
    Magenta(Color(0xFFD80073)),
    Crimson(Color(0xFFA20025)),
    Red(Color(0xFFE51400)),
    Orange(Color(0xFFFA6800)),
    Amber(Color(0xFFF0A30A)),
    Yellow(Color(0xFFE3C800)),
    Brown(Color(0xFF825A2C)),
    Olive(Color(0xFF6D8764)),
    Steel(Color(0xFF647687)),
    Mauve(Color(0xFF76608A)),
    Taupe(Color(0xFF87794E));

    companion object {
        fun fromName(name: String?): MetroAccent = entries.firstOrNull { it.name == name } ?: Cyan
    }
}

/**
 * The active Metro accent. It is snapshot state, so palettes that read it
 * recompose when the accent changes, and widgets can read it without a ViewModel.
 */
object MetroColors {
    private val accentState = mutableStateOf(MetroAccent.Cyan.color)
    private val posterOverrideState = mutableStateOf<Color?>(null)

    /** Poster-following accent wins while a detail is open (hunt4-I). */
    val accent: Color get() = posterOverrideState.value ?: accentState.value

    fun setAccent(accent: MetroAccent) {
        accentState.value = accent.color
    }

    fun setPosterOverride(color: Color?) {
        posterOverrideState.value = color?.copy(alpha = 1f)
    }

    val Green = Color(0xFF60A917)
    val Amber = Color(0xFFF0A30A)
    val Red = Color(0xFFE51400)
    val Cyan = Color(0xFF1BA1E2)
    val Orange = Color(0xFFFA6800)
    val Yellow = Color(0xFFE3C800)
}

/**
 * True while the Metro style is on screen. Read by the square-shape shims below,
 * so every composable that builds a shape recomposes the moment it flips.
 */
object MetroState {
    var active by mutableStateOf(false)
}

/**
 * True while the Neo-Brutalism style is on screen. Read by the shape shims
 * below so Neo corners cap at the style's 8dp everywhere — a pill or a
 * 28dp sheet corner built anywhere in the package lands on the same
 * square-ish radius as the bordered hard-shadow surfaces, instead of
 * staying round while the rest of the screen goes brutalist.
 */
object NeoState {
    var active by mutableStateOf(false)
}

/** Neo-Brutalism corner cap: no package shape rounds past this. */
private val NeoCornerCap = 8.dp

// ------------------------------------------------------------- square shapes

private val MetroSquare = FoundationRoundedCornerShape(0.dp)

/*
 * These shadow androidx.compose.foundation.shape.RoundedCornerShape and
 * CircleShape for everything in this package (files here no longer import the
 * originals). In Metro they return square corners, in Cyber chamfered (cut)
 * corners (see CyberTheme.kt), in Neo-Brutalism corners capped at 8dp;
 * elsewhere they are exactly the Compose shapes.
 * The return type is the common supertype, CornerBasedShape. Because
 * MetroState and CyberState are snapshot state, reading them while composing
 * subscribes the caller, so no call site needs to know about either style.
 */

fun RoundedCornerShape(size: Dp): CornerBasedShape = when {
    MetroState.active -> MetroSquare
    CyberState.active -> cyberChamfer(size)
    NeoState.active -> FoundationRoundedCornerShape(minOf(size, NeoCornerCap))
    else -> FoundationRoundedCornerShape(size)
}

fun RoundedCornerShape(size: Float): CornerBasedShape = when {
    MetroState.active -> MetroSquare
    CyberState.active -> cyberChamferPx(size)
    // Float sizes are px at the call site; the cap is applied in dp by the
    // Dp overload, and px callers pass small radii already.
    else -> FoundationRoundedCornerShape(size)
}

fun RoundedCornerShape(percent: Int): CornerBasedShape = when {
    MetroState.active -> MetroSquare
    CyberState.active -> cyberChamferPercent(percent)
    NeoState.active -> FoundationRoundedCornerShape(NeoCornerCap)
    else -> FoundationRoundedCornerShape(percent)
}

fun RoundedCornerShape(size: CornerSize): CornerBasedShape = when {
    MetroState.active -> MetroSquare
    CyberState.active -> cyberChamferCorner(size)
    NeoState.active -> FoundationRoundedCornerShape(NeoCornerCap)
    else -> FoundationRoundedCornerShape(size)
}

fun RoundedCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp
): CornerBasedShape = when {
    MetroState.active -> MetroSquare
    CyberState.active -> cyberChamferCorners(topStart, topEnd, bottomEnd, bottomStart)
    NeoState.active -> FoundationRoundedCornerShape(
        minOf(topStart, NeoCornerCap), minOf(topEnd, NeoCornerCap),
        minOf(bottomEnd, NeoCornerCap), minOf(bottomStart, NeoCornerCap)
    )
    else -> FoundationRoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)
}

fun RoundedCornerShape(
    topStartPercent: Int = 0,
    topEndPercent: Int = 0,
    bottomEndPercent: Int = 0,
    bottomStartPercent: Int = 0
): CornerBasedShape = when {
    MetroState.active -> MetroSquare
    NeoState.active -> FoundationRoundedCornerShape(NeoCornerCap)
    CyberState.active -> cyberChamferCornersPercent(
        topStartPercent, topEndPercent, bottomEndPercent, bottomStartPercent
    )
    else -> FoundationRoundedCornerShape(
        topStartPercent, topEndPercent, bottomEndPercent, bottomStartPercent
    )
}

/**
 * A circle everywhere except Metro, where circles become squares, and Cyber,
 * where they become octagons.
 */
val CircleShape: Shape
    get() = when {
        MetroState.active -> RectangleShape
        CyberState.active -> CyberOctagon
        // Neo icon buttons, chips and dots are square-ish tiles, not discs.
        NeoState.active -> FoundationRoundedCornerShape(NeoCornerCap)
        else -> FoundationCircleShape
    }

/** A circle that stays round in every style, for the few Metro elements that are round by design. */
val TrueCircleShape: Shape = FoundationCircleShape

// ---------------------------------------------------------------- typography

/**
 * Segoe-style text built from the system sans-serif family. Light for large
 * type, regular for body. Every weight from medium up maps to the system
 * medium face, so the heavy weights used throughout the app read as a calm
 * semibold instead of a shout.
 */
@OptIn(ExperimentalTextApi::class)
val MetroFontFamily: FontFamily = FontFamily(
    Font(DeviceFontFamilyName("sans-serif-light"), FontWeight.Light),
    Font(DeviceFontFamilyName("sans-serif"), FontWeight.Normal),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.Medium),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.SemiBold),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.Bold),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.ExtraBold),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.Black)
)

private fun TextStyle.metro(weight: FontWeight? = null): TextStyle = copy(
    fontFamily = MetroFontFamily,
    fontWeight = weight ?: fontWeight,
    letterSpacing = 0.sp
)

val MetroTypography: Typography by lazy {
    val t = Typography()
    Typography(
        displayLarge = t.displayLarge.metro(FontWeight.Light),
        displayMedium = t.displayMedium.metro(FontWeight.Light),
        displaySmall = t.displaySmall.metro(FontWeight.Light),
        headlineLarge = t.headlineLarge.metro(FontWeight.Light),
        headlineMedium = t.headlineMedium.metro(FontWeight.Light),
        headlineSmall = t.headlineSmall.metro(FontWeight.Light),
        titleLarge = t.titleLarge.metro(FontWeight.Light),
        titleMedium = t.titleMedium.metro(FontWeight.Medium),
        titleSmall = t.titleSmall.metro(FontWeight.Medium),
        bodyLarge = t.bodyLarge.metro(FontWeight.Normal),
        bodyMedium = t.bodyMedium.metro(FontWeight.Normal),
        bodySmall = t.bodySmall.metro(FontWeight.Normal),
        labelLarge = t.labelLarge.metro(FontWeight.Medium),
        labelMedium = t.labelMedium.metro(FontWeight.Medium),
        labelSmall = t.labelSmall.metro(FontWeight.Medium)
    )
}

/** Material components (dialogs, menus, fields, sliders) get square corners too. */
val MetroShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

/** Section label style: small, spaced, lower-case-friendly caps used above groups. */
val MetroLabelStyle = TextStyle(
    fontFamily = MetroFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    letterSpacing = 0.6.sp
)

// ---------------------------------------------------------- material scheme

/**
 * Material 3 scheme for stock components inside the Metro style.
 *
 * The twenty Metro accents stay bright as fills (palette + containers), but
 * Material's dual-use tokens take the AA foreground variant: Lime/Yellow/
 * Amber as text on white managed only ~1.7-2.1:1, Crimson on black 2.56:1.
 * `inversePrimary` is likewise adjusted against the inverse surface it sits
 * on, instead of reusing the raw accent.
 */
internal fun metroColorScheme(p: SeriePalette): ColorScheme {
    val inverseSurface = if (p.isLight) Color.Black else Color.White
    val scheme = if (p.isLight) lightColorScheme() else darkColorScheme()
    return scheme.copy(
        primary = p.accentForeground,
        onPrimary = contrastOn(p.accentForeground),
        primaryContainer = p.accent,
        onPrimaryContainer = p.onAccent,
        secondary = p.accentForeground,
        onSecondary = contrastOn(p.accentForeground),
        secondaryContainer = p.chip,
        onSecondaryContainer = p.text,
        tertiary = p.infoForeground,
        onTertiary = contrastOn(p.infoForeground),
        tertiaryContainer = p.info,
        onTertiaryContainer = contrastOn(p.info),
        background = p.bg,
        onBackground = p.text,
        surface = p.bg,
        onSurface = p.text,
        surfaceVariant = p.chip,
        onSurfaceVariant = p.muted,
        surfaceTint = Color.Transparent,
        outline = p.muted,
        outlineVariant = p.chip,
        error = p.dangerForeground,
        onError = contrastOn(p.dangerForeground),
        errorContainer = p.danger,
        onErrorContainer = contrastOn(p.danger),
        inverseSurface = inverseSurface,
        inverseOnSurface = contrastOn(inverseSurface),
        inversePrimary = accessibleForeground(p.accent, listOf(inverseSurface)),
        scrim = Color.Black,
        surfaceBright = p.bg,
        surfaceDim = p.surface,
        surfaceContainerLowest = p.bg,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.card,
        surfaceContainerHigh = p.elevated,
        surfaceContainerHighest = p.chip
    )
}

// -------------------------------------------------------------------- motion

/**
 * The Metro press: the tile tips away from the finger instead of just shrinking.
 * The press position decides which edge dips, like pushing on a physical tile.
 * Draw-phase only, so it never causes a re-layout.
 */
@Composable
internal fun Modifier.metroTilt(interactionSource: MutableInteractionSource): Modifier {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var pressPoint by remember { mutableStateOf(Offset.Unspecified) }
    var pressed by remember { mutableStateOf(false) }

    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    pressPoint = interaction.pressPosition
                    pressed = true
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                else -> Unit
            }
        }
    }

    val amount by animateFloatAsState(
        targetValue = if (pressed && !LocalReduceMotion.current) 1f else 0f,
        animationSpec = motionSpec(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)),
        label = "metroTilt"
    )

    return this
        .onSizeChanged { size = it }
        .graphicsLayer {
            val w = size.width.coerceAtLeast(1).toFloat()
            val h = size.height.coerceAtLeast(1).toFloat()
            val nx = if (pressPoint.isSpecified) ((pressPoint.x / w) - 0.5f) * 2f else 0f
            val ny = if (pressPoint.isSpecified) ((pressPoint.y / h) - 0.5f) * 2f else 0f
            rotationY = nx.coerceIn(-1f, 1f) * 8f * amount
            rotationX = -ny.coerceIn(-1f, 1f) * 8f * amount
            val shrink = 1f - 0.035f * amount
            scaleX = shrink
            scaleY = shrink
            cameraDistance = 14f * density
        }
}

/**
 * Turnstile page transition: each page swings around its leading edge as it
 * enters or leaves, the signature Metro navigation motion.
 */
@Composable
fun Modifier.metroTurnstile(
    pagerState: PagerState,
    page: Int,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr
): Modifier {
    // Reduce Motion (#183): pages sit flat, no turnstile swing.
    if (LocalReduceMotion.current) return this
    return graphicsLayer {
        // 0 for the settled page, -1/+1 for the neighbours. In RTL the
        // pager lays pages right-to-left, so the hinge edge and swing
        // direction mirror: negate the offset before deriving both.
        val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
        val directed = if (layoutDirection == LayoutDirection.Rtl) -offset else offset
        val clamped = directed.coerceIn(-1f, 1f)
        transformOrigin = TransformOrigin(if (clamped > 0f) 1f else 0f, 0.5f)
        // Keep the turnstile subtle: heavy rotation + alpha on full-screen
        // layers competes with pager scrolling and drops frames.
        rotationY = clamped * 14f
        alpha = 1f - abs(clamped) * 0.2f
        cameraDistance = 16f * density
    }
}
