package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/*
 * Cyber: the neon-terminal / sci-fi cyberpunk look.
 *
 * The idea is "a hacked console seen through a CRT", expressed in six layers that
 * all key off ONE source of truth, the neon accent ([CyberColors]):
 *
 *  1. Colour    void-black canvas, deep navy panels, one neon accent plus a paired
 *               secondary neon (duotone) used for gradients and glitch fringes.
 *               Palette lives in Theme.kt (CyberDark / CyberLight).
 *  2. Shape     chamfered (cut) corners instead of rounded ones. Like Metro's
 *               square shim, [RoundedCornerShape] / [CircleShape] are shadowed
 *               in MetroTheme.kt so every call site goes angular for free.
 *  3. Type      monospace everywhere, wide tracking on labels, a soft neon text
 *               glow on titles ([cyberTypography]).
 *  4. Light     panels are drawn with a neon edge, a faint outer halo and HUD
 *               corner ticks ([cyberPanel]); progress is a segmented energy bar.
 *  5. Space     a graph-paper grid and two drifting colour glows behind
 *               everything ([CyberBackdrop]).
 *  6. Screen    one full-screen CRT pass on top: scanlines, vignette, chromatic
 *               edge tint and a one-shot boot sweep ([CyberOverlay]).
 *
 * Rules the implementation keeps on purpose:
 *  - No endless animations. An idle screen must stay idle (battery, and the
 *    Compose UI tests would never go idle). Every motion here is one-shot or a
 *    short, finite blink. The single exception is [CyberIndeterminateProgressBar]:
 *    it animates only while an import is actually running, never at idle.
 *  - "Reduce transparency" switches every glow / scanline off through
 *    [SeriePalette.cyberEffects]; the angular shapes, mono type and colours stay.
 *  - Light mode is a printed-blueprint variant: same shapes, grid and mono type,
 *    but hard ink-dark accents and no glow (neon on white is unreadable).
 */

// ------------------------------------------------------------------ accents

/**
 * Selectable neon accents. Every accent carries a [pair]: the second neon of the
 * duotone, used where a gradient or a glitch fringe needs two colours.
 */
enum class CyberAccent(val color: Color, val pair: Color) {
    Cyan(Color(0xFF00F0FF), Color(0xFFFF2BD6)),
    Matrix(Color(0xFF00FF41), Color(0xFF00E5FF)),
    Magenta(Color(0xFFFF2BD6), Color(0xFF00F0FF)),
    Violet(Color(0xFFB04DFF), Color(0xFFFF3DA8)),
    Amber(Color(0xFFFFB000), Color(0xFFFF4D00)),
    Crimson(Color(0xFFFF2A55), Color(0xFFFFB000)),
    Lime(Color(0xFFC6FF00), Color(0xFF00FF9C)),
    Azure(Color(0xFF3D8BFF), Color(0xFF00F0FF));

    companion object {
        fun fromName(name: String?): CyberAccent = entries.firstOrNull { it.name == name } ?: Cyan
    }
}

/**
 * Fixed Cyber tokens plus the active accent. The accent is snapshot state, so
 * palettes that read it recompose when it changes and widgets can read it
 * without a ViewModel (same pattern as [MetroColors]).
 */
object CyberColors {
    private val accentState = mutableStateOf(CyberAccent.Cyan.color)
    private val pairState = mutableStateOf(CyberAccent.Cyan.pair)

    val accent: Color get() = accentState.value
    val pair: Color get() = pairState.value

    fun setAccent(accent: CyberAccent) {
        accentState.value = accent.color
        pairState.value = accent.pair
    }

    // Surfaces: the darker the deeper. Slightly blue-shifted blacks read as "screen", not "ink".
    val Void = Color(0xFF04060C)
    val Panel = Color(0xFF0A101C)
    val PanelHigh = Color(0xFF111A2D)
    val Inset = Color(0xFF0D1626)
    val Bar = Color(0xFF080D18)

    // Text on the dark canvas.
    val Ink = Color(0xFFD7E8F5)
    val Dim = Color(0xFF7F99B0)

    // Signal colours. Hot and saturated: they are status lights, not decoration.
    val Green = Color(0xFF2BFF88)
    val Yellow = Color(0xFFFFE62E)
    val Red = Color(0xFFFF3B6B)
    val Cyan = Color(0xFF19E6FF)
    val Orange = Color(0xFFFF7A1A)
    val Gold = Color(0xFFFFC21A)

    // Printed-blueprint (light) surfaces and ink.
    val PaperBg = Color(0xFFE9F1F6)
    val PaperCard = Color(0xFFF7FBFD)
    val PaperSurface = Color(0xFFF1F7FA)
    val PaperChip = Color(0xFFDCE8F0)
    val PaperInk = Color(0xFF07131F)
    val PaperDim = Color(0xFF45596B)
}

/**
 * True while the Cyber style is on screen. Read by the angular-shape shims in
 * MetroTheme.kt so every call site goes chamfered the moment it flips.
 */
object CyberState {
    var active by mutableStateOf(false)
}

/** Text/icon colour on a neon fill: near-black unless the neon is genuinely dark. */
fun cyberContrastOn(background: Color): Color =
    if (background.luminance() > 0.2f) Color(0xFF03060C) else Color.White

/** Neon darkened into printing ink so it keeps 3:1 against the pale blueprint canvas. */
fun cyberInk(neon: Color): Color = lerp(neon, Color.Black, 0.52f)

/** The accent's duotone partner, ink-darkened on the light variant. */
fun cyberPair(p: SeriePalette): Color =
    if (p.isLight) cyberInk(CyberColors.pair) else CyberColors.pair

// ------------------------------------------------------------------- shapes

/*
 * The chamfer: only the top-start and bottom-end corners are cut, the other two
 * stay sharp. That asymmetric notch is the classic sci-fi HUD silhouette, and it
 * leaves the two square corners free for the corner ticks drawn by [cyberPanel].
 */

private fun cyberCut(size: Dp): Dp =
    if (size.value <= 0f) 0.dp else size.value.times(0.55f).coerceIn(3f, 14f).dp

internal fun cyberChamfer(size: Dp): CornerBasedShape {
    val c = cyberCut(size)
    return CutCornerShape(topStart = c, topEnd = 0.dp, bottomEnd = c, bottomStart = 0.dp)
}

internal fun cyberChamferPx(size: Float): CornerBasedShape {
    val c = if (size <= 0f) 0f else (size * 0.55f).coerceAtLeast(3f)
    return CutCornerShape(topStart = c, topEnd = 0f, bottomEnd = c, bottomStart = 0f)
}

internal fun cyberChamferPercent(percent: Int): CornerBasedShape {
    val c = percent.coerceIn(0, 24)
    return CutCornerShape(
        topStartPercent = c,
        topEndPercent = 0,
        bottomEndPercent = c,
        bottomStartPercent = 0
    )
}

internal fun cyberChamferCorner(size: CornerSize): CornerBasedShape = CutCornerShape(size)

internal fun cyberChamferCorners(
    topStart: Dp,
    topEnd: Dp,
    bottomEnd: Dp,
    bottomStart: Dp
): CornerBasedShape = CutCornerShape(
    topStart = cyberCut(topStart),
    topEnd = cyberCut(topEnd),
    bottomEnd = cyberCut(bottomEnd),
    bottomStart = cyberCut(bottomStart)
)

internal fun cyberChamferCornersPercent(
    topStartPercent: Int,
    topEndPercent: Int,
    bottomEndPercent: Int,
    bottomStartPercent: Int
): CornerBasedShape = CutCornerShape(
    topStartPercent = topStartPercent.coerceIn(0, 24),
    topEndPercent = topEndPercent.coerceIn(0, 24),
    bottomEndPercent = bottomEndPercent.coerceIn(0, 24),
    bottomStartPercent = bottomStartPercent.coerceIn(0, 24)
)

/** What a circle becomes in Cyber: a regular octagon. 30 % cuts on a square is the octagon. */
internal val CyberOctagon: Shape = CutCornerShape(percent = 30)

/** Material components (dialogs, menus, sheets, fields) get the chamfer too. */
val CyberShapes: Shapes
    get() = Shapes(
        extraSmall = CutCornerShape(topStart = 3.dp, topEnd = 0.dp, bottomEnd = 3.dp, bottomStart = 0.dp),
        small = CutCornerShape(topStart = 5.dp, topEnd = 0.dp, bottomEnd = 5.dp, bottomStart = 0.dp),
        medium = CutCornerShape(topStart = 8.dp, topEnd = 0.dp, bottomEnd = 8.dp, bottomStart = 0.dp),
        large = CutCornerShape(topStart = 12.dp, topEnd = 0.dp, bottomEnd = 12.dp, bottomStart = 0.dp),
        extraLarge = CutCornerShape(topStart = 16.dp, topEnd = 0.dp, bottomEnd = 16.dp, bottomStart = 0.dp)
    )

// --------------------------------------------------------------- typography

private val CyberMono = FontFamily.Monospace

private fun TextStyle.cyber(weight: FontWeight, spacing: Float, glow: Color? = null): TextStyle = copy(
    fontFamily = CyberMono,
    fontWeight = weight,
    letterSpacing = spacing.sp,
    shadow = glow?.let { Shadow(color = it, offset = Offset.Zero, blurRadius = 14f) }
)

/**
 * Monospace type. Titles and displays carry a soft neon glow in [accent]; body
 * and label styles stay glow-free so small text never smears. Pass
 * `glow = false` for the light/blueprint variant and when effects are reduced.
 */
fun cyberTypography(accent: Color, glow: Boolean): Typography {
    val t = Typography()
    val g = if (glow) accent.copy(alpha = 0.55f) else null
    return Typography(
        displayLarge = t.displayLarge.cyber(FontWeight.Bold, -0.5f, g),
        displayMedium = t.displayMedium.cyber(FontWeight.Bold, -0.3f, g),
        displaySmall = t.displaySmall.cyber(FontWeight.Bold, 0f, g),
        headlineLarge = t.headlineLarge.cyber(FontWeight.Bold, 0f, g),
        headlineMedium = t.headlineMedium.cyber(FontWeight.Bold, 0f, g),
        headlineSmall = t.headlineSmall.cyber(FontWeight.Bold, 0.2f, g),
        titleLarge = t.titleLarge.cyber(FontWeight.Bold, 0.4f, g),
        titleMedium = t.titleMedium.cyber(FontWeight.SemiBold, 0.4f, g),
        titleSmall = t.titleSmall.cyber(FontWeight.SemiBold, 0.4f),
        bodyLarge = t.bodyLarge.cyber(FontWeight.Normal, 0f),
        bodyMedium = t.bodyMedium.cyber(FontWeight.Normal, 0f),
        bodySmall = t.bodySmall.cyber(FontWeight.Normal, 0f),
        labelLarge = t.labelLarge.cyber(FontWeight.SemiBold, 0.8f),
        labelMedium = t.labelMedium.cyber(FontWeight.SemiBold, 0.8f),
        labelSmall = t.labelSmall.cyber(FontWeight.SemiBold, 0.8f)
    )
}

// ------------------------------------------------------------ material scheme

/** Material 3 scheme so stock components (switches, sliders, fields, dialogs) turn neon, never purple. */
internal fun cyberColorScheme(p: SeriePalette): ColorScheme {
    val onDanger = cyberContrastOn(p.danger)
    val container = p.accent.copy(alpha = 0.18f).compositeOver(p.bg)
    val outline = p.accent.copy(alpha = if (p.isLight) 0.75f else 0.50f).compositeOver(p.bg)
    return if (p.isLight) {
        lightColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = container,
            onPrimaryContainer = p.text,
            secondary = cyberPair(p),
            onSecondary = cyberContrastOn(cyberPair(p)),
            secondaryContainer = p.chip,
            onSecondaryContainer = p.text,
            tertiary = p.info,
            onTertiary = cyberContrastOn(p.info),
            tertiaryContainer = p.info.copy(alpha = 0.16f).compositeOver(p.bg),
            onTertiaryContainer = p.text,
            background = p.bg,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.chip,
            onSurfaceVariant = p.muted,
            surfaceTint = Color.Transparent,
            outline = outline,
            outlineVariant = p.border,
            error = p.danger,
            onError = onDanger,
            errorContainer = p.danger.copy(alpha = 0.16f).compositeOver(p.bg),
            onErrorContainer = p.danger,
            inverseSurface = CyberColors.Void,
            inverseOnSurface = CyberColors.Ink,
            inversePrimary = CyberColors.accent,
            scrim = Color.Black,
            surfaceBright = p.elevated,
            surfaceDim = p.chip,
            surfaceContainerLowest = p.bg,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.card,
            surfaceContainerHigh = p.elevated,
            surfaceContainerHighest = p.chip
        )
    } else {
        darkColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = container,
            onPrimaryContainer = p.text,
            secondary = cyberPair(p),
            onSecondary = cyberContrastOn(cyberPair(p)),
            secondaryContainer = p.chip,
            onSecondaryContainer = p.text,
            tertiary = p.info,
            onTertiary = cyberContrastOn(p.info),
            tertiaryContainer = p.info.copy(alpha = 0.20f).compositeOver(p.bg),
            onTertiaryContainer = p.text,
            background = p.bg,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.chip,
            onSurfaceVariant = p.muted,
            surfaceTint = Color.Transparent,
            outline = outline,
            outlineVariant = p.border,
            error = p.danger,
            onError = onDanger,
            errorContainer = p.danger.copy(alpha = 0.20f).compositeOver(p.bg),
            onErrorContainer = p.danger,
            inverseSurface = CyberColors.Ink,
            inverseOnSurface = CyberColors.Void,
            inversePrimary = CyberColors.accent,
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

// -------------------------------------------------------------------- panel

/**
 * The Cyber surface: a filled, chamfered panel with a neon edge, a faint outer
 * halo, a top-down accent sheen and HUD corner ticks on the two square corners.
 *
 * [fill] should be opaque; [elevated] brightens the edge and halo for floating
 * chrome (bars, sheets). Everything that is "light" (halo, sheen) is skipped
 * when [SeriePalette.cyberEffects] is off or in the blueprint variant.
 */
internal fun Modifier.cyberPanel(
    p: SeriePalette,
    shape: Shape,
    fill: Color,
    elevated: Boolean = false,
    withBorder: Boolean = true
): Modifier {
    val neon = p.accent
    val glow = p.cyberEffects && !p.isLight
    val edge = when {
        p.isLight -> neon.copy(alpha = 0.85f)
        elevated -> neon.copy(alpha = 0.70f)
        else -> neon.copy(alpha = 0.50f)
    }
    return this
        .then(
            if (glow) {
                Modifier.drawBehind {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val halo = 7.dp.toPx()
                    drawOutline(
                        outline = outline,
                        color = neon.copy(alpha = if (elevated) 0.10f else 0.06f),
                        style = Stroke(width = halo)
                    )
                    drawOutline(
                        outline = outline,
                        color = neon.copy(alpha = if (elevated) 0.18f else 0.11f),
                        style = Stroke(width = halo / 2.5f)
                    )
                }
            } else Modifier
        )
        .clip(shape)
        .background(fill)
        .then(
            if (glow) {
                Modifier.background(
                    Brush.verticalGradient(
                        0f to neon.copy(alpha = 0.08f),
                        0.45f to Color.Transparent,
                        1f to Color.Transparent
                    )
                )
            } else Modifier
        )
        .then(if (withBorder) Modifier.border(1.dp, edge, shape) else Modifier)
        .drawBehind {
            // HUD ticks on the two uncut corners. Skipped on small controls, where
            // they would crowd the content (and on octagons, where no corner is square).
            if (size.height >= 30.dp.toPx() && size.width >= 56.dp.toPx()) {
                val len = 9.dp.toPx()
                val sw = 2.dp.toPx()
                val inset = sw / 2f
                // The chamfer cuts topStart/bottomEnd, which swap physical
                // sides in RTL; ticks belong on the two square corners
                // (topEnd + bottomStart), wherever they physically are.
                if (layoutDirection == LayoutDirection.Rtl) {
                    drawLine(neon, Offset(0f, inset), Offset(len, inset), sw)
                    drawLine(neon, Offset(inset, 0f), Offset(inset, len), sw)
                    drawLine(neon, Offset(size.width - len, size.height - inset), Offset(size.width, size.height - inset), sw)
                    drawLine(neon, Offset(size.width - inset, size.height - len), Offset(size.width - inset, size.height), sw)
                } else {
                    drawLine(neon, Offset(size.width - len, inset), Offset(size.width, inset), sw)
                    drawLine(neon, Offset(size.width - inset, 0f), Offset(size.width - inset, len), sw)
                    drawLine(neon, Offset(0f, size.height - inset), Offset(len, size.height - inset), sw)
                    drawLine(neon, Offset(inset, size.height - len), Offset(inset, size.height), sw)
                }
            }
        }
}

// ----------------------------------------------------------------- backdrop

/**
 * The canvas behind everything: void black, a graph-paper grid (major line every
 * fourth cell), a cyan glow top-left, a paired-neon glow bottom-right and a
 * faint horizon glow along the bottom edge. Static: nothing here animates.
 */
@Composable
internal fun CyberBackdrop(p: SeriePalette, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(p.bg)
            .drawWithCache {
                if (size.minDimension <= 0f) return@drawWithCache onDrawBehind { }
                val neon = p.accent
                val pair = cyberPair(p)
                val light = p.isLight
                val fx = p.cyberEffects && !light
                val cell = 28.dp.toPx()
                val hair = 1f
                val minor = Path()
                val major = Path()
                var i = 0
                var x = 0f
                while (x <= size.width) {
                    val r = Rect(x, 0f, x + hair, size.height)
                    if (i % 4 == 0) major.addRect(r) else minor.addRect(r)
                    x += cell
                    i++
                }
                i = 0
                var y = 0f
                while (y <= size.height) {
                    val r = Rect(0f, y, size.width, y + hair)
                    if (i % 4 == 0) major.addRect(r) else minor.addRect(r)
                    y += cell
                    i++
                }
                val orbA = Brush.radialGradient(
                    colors = listOf(neon.copy(alpha = 0.17f), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.08f),
                    radius = size.width * 0.80f
                )
                val orbB = Brush.radialGradient(
                    colors = listOf(pair.copy(alpha = 0.13f), Color.Transparent),
                    center = Offset(size.width * 0.95f, size.height * 0.90f),
                    radius = size.width * 0.90f
                )
                val horizon = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, neon.copy(alpha = 0.07f)),
                    startY = size.height * 0.78f,
                    endY = size.height
                )
                onDrawBehind {
                    if (fx) {
                        drawRect(orbA)
                        drawRect(orbB)
                        drawRect(horizon)
                    }
                    drawPath(minor, neon.copy(alpha = if (light) 0.07f else 0.045f))
                    drawPath(major, neon.copy(alpha = if (light) 0.13f else 0.085f))
                }
            }
    )
}

// ------------------------------------------------------------------ CRT pass

/**
 * Full-screen CRT pass drawn above the whole app: scanlines, an edge vignette,
 * a faint chromatic tint on the left/right edges and a single boot sweep that
 * runs when the style (or its accent) appears. Draw-only, so it never intercepts
 * touches, and static after the sweep. Compose nothing at all when effects are
 * off or the blueprint variant is active.
 */
@Composable
internal fun CyberOverlay(p: SeriePalette, modifier: Modifier = Modifier) {
    if (!p.isCyber || !p.cyberEffects || p.isLight) return
    val reduceMotion = LocalReduceMotion.current
    val sweep = remember { Animatable(1f) }
    val accent = CyberColors.accent
    LaunchedEffect(accent, reduceMotion) {
        if (reduceMotion) {
            sweep.snapTo(1f)
        } else {
            sweep.snapTo(0f)
            sweep.animateTo(1f, tween(durationMillis = 1300, easing = LinearEasing))
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                if (size.minDimension <= 0f) return@drawWithCache onDrawBehind { }
                val neon = p.accent
                val pair = cyberPair(p)
                val lines = Path()
                val step = 3.dp.toPx().coerceAtLeast(2f)
                val thick = 1f
                var y = 0f
                while (y < size.height) {
                    lines.addRect(Rect(0f, y, size.width, y + thick))
                    y += step
                }
                val vignette = Brush.radialGradient(
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.50f),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.maxDimension * 0.75f
                )
                val fringe = Brush.horizontalGradient(
                    0f to pair.copy(alpha = 0.06f),
                    0.10f to Color.Transparent,
                    0.90f to Color.Transparent,
                    1f to neon.copy(alpha = 0.06f)
                )
                val band = 120.dp.toPx()
                onDrawBehind {
                    drawPath(lines, Color.Black.copy(alpha = 0.12f))
                    drawRect(vignette)
                    drawRect(fringe)
                    val s = sweep.value
                    if (s < 1f) {
                        val top = (size.height + band) * s - band
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    neon.copy(alpha = 0.20f * (1f - s)),
                                    Color.Transparent
                                ),
                                startY = top,
                                endY = top + band
                            ),
                            topLeft = Offset(0f, top),
                            size = Size(size.width, band)
                        )
                    }
                }
            }
    )
}

// ------------------------------------------------------------- small pieces

/**
 * Terminal block cursor. Blinks a few times, then rests solid: a finite loop,
 * so it never keeps the frame clock or the UI tests busy.
 */
@Composable
internal fun CyberCursor(
    color: Color,
    modifier: Modifier = Modifier,
    width: Dp = 9.dp,
    height: Dp = 18.dp
) {
    val reduceMotion = LocalReduceMotion.current
    var on by remember { mutableStateOf(true) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            on = true
            return@LaunchedEffect
        }
        repeat(8) {
            delay(450)
            on = !on
        }
        on = true
    }
    Box(
        modifier
            .size(width, height)
            .background(if (on) color else Color.Transparent)
    )
}

/**
 * Segmented "energy" progress bar: a duotone fill cut into cells, a bright head
 * where the energy ends, and a sharp rectangular track.
 */
@Composable
internal fun CyberProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    colors: List<Color>? = null,
    track: Color? = null,
    height: Dp? = null
) {
    val p = LocalPalette.current
    val reduceMotion = LocalReduceMotion.current
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap() else SerieeMotion.SmoothSpring,
        label = "cyberProgress"
    )
    val fillColors = progressGradientColors(colors, p.primary, cyberPair(p))
    val trackColor = track ?: p.chip
    val glow = p.cyberEffects && !p.isLight
    Box(
        modifier = modifier
            .height(height ?: 8.dp)
            .progressSemantics(fraction.coerceIn(0f, 1f))
            .clip(RectangleShape)
            .background(trackColor)
            .drawBehind {
                // Fill grows from the start edge (right in RTL); the head
                // sits on the leading edge and the gradient runs with it.
                val rtl = layoutDirection == LayoutDirection.Rtl
                val w = size.width * animated
                if (w > 0f) {
                    val fillX = if (rtl) size.width - w else 0f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            if (rtl) fillColors.reversed() else fillColors,
                            startX = fillX,
                            endX = fillX + w
                        ),
                        topLeft = Offset(fillX, 0f),
                        size = Size(w, size.height)
                    )
                    // Cell gaps, painted in the track colour over the fill.
                    val seg = 6.dp.toPx()
                    val gap = 1.5.dp.toPx()
                    var x = seg
                    while (x < w) {
                        val gapX = if (rtl) size.width - x else x - gap
                        drawRect(trackColor, Offset(gapX, 0f), Size(gap, size.height))
                        x += seg
                    }
                    // Bright head with a short bloom behind it.
                    val headX = if (rtl) fillX else (w - 2.dp.toPx()).coerceAtLeast(0f)
                    if (glow) {
                        val bloomW = 7.dp.toPx().coerceAtMost(w)
                        val bloomX = if (rtl) fillX else (w - 7.dp.toPx()).coerceAtLeast(0f)
                        drawRect(
                            fillColors.last().copy(alpha = 0.30f),
                            Offset(bloomX, 0f),
                            Size(bloomW, size.height)
                        )
                    }
                    drawRect(
                        Color.White.copy(alpha = 0.92f),
                        Offset(headX, 0f),
                        Size(2.dp.toPx().coerceAtMost(w), size.height)
                    )
                }
            }
    )
}

/**
 * Indeterminate sibling of [CyberProgressBar] for the import sheet: the track is
 * cut into cells and a bright head sweeps across them, leaving a short fading
 * trail. This is the one endless animation Cyber allows itself, and only because
 * it is composed solely while an import is in flight — it never runs at idle.
 */
@Composable
internal fun CyberIndeterminateProgressBar(
    modifier: Modifier = Modifier,
    fillColor: Color? = null,
    trackColor: Color? = null,
    height: Dp = 3.dp,
    cells: Int = 16
) {
    val reduceMotion = LocalReduceMotion.current
    if (reduceMotion) {
        CyberIndeterminateProgressBarStatic(modifier, fillColor, trackColor, height, cells)
    } else {
        CyberIndeterminateProgressBarAnimated(modifier, fillColor, trackColor, height, cells)
    }
}

@Composable
private fun CyberIndeterminateProgressBarStatic(
    modifier: Modifier = Modifier,
    fillColor: Color? = null,
    trackColor: Color? = null,
    height: Dp = 3.dp,
    cells: Int = 16
) {
    val p = LocalPalette.current
    val resolvedFill = fillColor ?: p.primary
    val resolvedTrack = trackColor ?: p.chip
    Box(
        modifier = modifier
            .height(height)
            .progressSemantics()
            .clip(RectangleShape)
            .background(resolvedTrack)
            .drawBehind {
                val gap = 1.5.dp.toPx()
                val cellW = size.width / cells
                val head = cells / 2
                val rtl = layoutDirection == LayoutDirection.Rtl
                for (i in 0 until cells) {
                    val behind = (head - i).toFloat()
                    val lit = when {
                        behind < 0f -> 0.22f
                        behind <= 4f -> 1f - (behind / 4f) * 0.78f
                        else -> 0.22f
                    }
                    // Cell 0 is the start edge (right in RTL).
                    val cell = if (rtl) cells - 1 - i else i
                    drawRect(
                        color = resolvedFill.copy(alpha = lit),
                        topLeft = Offset(cell * cellW + gap / 2f, 0f),
                        size = Size((cellW - gap).coerceAtLeast(0f), size.height)
                    )
                }
            }
    )
}

@Composable
private fun CyberIndeterminateProgressBarAnimated(
    modifier: Modifier = Modifier,
    fillColor: Color? = null,
    trackColor: Color? = null,
    height: Dp = 3.dp,
    cells: Int = 16
) {
    val p = LocalPalette.current
    val resolvedFill = fillColor ?: p.primary
    val resolvedTrack = trackColor ?: p.chip
    val glow = p.cyberEffects && !p.isLight
    val transition = rememberInfiniteTransition(label = "cyberIndeterminateProgress")
    val sweep by transition.animateFloat(
        initialValue = -4f,
        targetValue = cells.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cyberIndeterminateSweep"
    )
    Box(
        modifier = modifier
            .height(height)
            .progressSemantics()
            .clip(RectangleShape)
            .background(resolvedTrack)
            .drawBehind {
                val gap = 1.5.dp.toPx()
                val cellW = size.width / cells
                val rtl = layoutDirection == LayoutDirection.Rtl
                for (i in 0 until cells) {
                    // Distance behind the sweep head: 0 at the head, growing along the trail.
                    val behind = sweep - i
                    val lit = when {
                        behind < 0f -> 0.22f
                        behind <= 4f -> 1f - (behind / 4f) * 0.78f
                        else -> 0.22f
                    }
                    // Sweep travels start-to-end (right-to-left in RTL).
                    val cell = if (rtl) cells - 1 - i else i
                    drawRect(
                        color = resolvedFill.copy(alpha = lit),
                        topLeft = Offset(cell * cellW + gap / 2f, 0f),
                        size = Size((cellW - gap).coerceAtLeast(0f), size.height)
                    )
                    // Bright core on the head cell, like CyberProgressBar's leading edge.
                    if (glow && behind >= 0f && behind < 1f) {
                        drawRect(
                            color = Color.White.copy(alpha = 0.55f * (1f - behind)),
                            topLeft = Offset(cell * cellW + gap / 2f, 0f),
                            size = Size((cellW - gap).coerceAtLeast(0f), size.height)
                        )
                    }
                }
            }
    )
}
