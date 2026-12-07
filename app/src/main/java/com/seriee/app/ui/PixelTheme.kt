package com.seriee.app.ui

import androidx.compose.animation.core.Easing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Pixel: chunky, colourful pixel art.
 *
 * How it is built (so it stays small and works on every screen):
 *  - The palettes in Theme.kt are flagged both `isNeoBrutalist` and `isPixel`. The
 *    Neo-Brutalism rendering path already gives every screen thick outlines, hard
 *    offset shadows and tactile presses, so Pixel reuses it instead of adding
 *    a second set of branches at ~500 call sites.
 *  - While [PixelState.active] is true:
 *      * [NeoBrutalistColors] returns the pixel colours (see NeoBrutalistTheme.kt),
 *      * the ui-package `RoundedCornerShape(...)` / `CircleShape` shims return
 *        [PixelCornerShape] (stair-step corners) — see MetroTheme.kt,
 *      * Neo shadows are drawn from the same stair-step outline,
 *      * progress bars become segmented HP bars,
 *      * typography switches to the bundled pixel fonts ([PixelTypography]).
 *  - [PixelState] is snapshot state, like [MetroState], so everything recomposes at once.
 */

// ------------------------------------------------------------------ accents

/** Selectable accent colours for the Pixel style. All are bright and take dark ink text. */
enum class PixelAccent(val color: Color) {
    Pink(Color(0xFFFF4F9A)),
    Cyan(Color(0xFF22D3EE)),
    Lime(Color(0xFF84E83B)),
    Orange(Color(0xFFFF8A1F)),
    Yellow(Color(0xFFFFD93D)),
    Purple(Color(0xFF9B5CFF)),
    Red(Color(0xFFFF4D4D)),
    Blue(Color(0xFF3B82F6));

    companion object {
        fun fromName(name: String?): PixelAccent = entries.firstOrNull { it.name == name } ?: Pink
    }
}

/** Colour tokens that are shared by the Pixel palettes and the Neo colour shim. */
object PixelColors {
    private val accentState = mutableStateOf(PixelAccent.Pink.color)

    /** Active accent. Snapshot state, so palettes that read it recompose on change. */
    val accent: Color get() = accentState.value

    fun setAccent(accent: PixelAccent) {
        accentState.value = accent.color
    }

    /** Near-black purple used for every outline, hard shadow and text-on-accent. */
    val Ink = Color(0xFF0A0516)

    // Light surfaces
    val Cream = Color(0xFFFFF4D6)
    val Paper = Color(0xFFFFFBEF)
    val Sand = Color(0xFFFFE9BC)
    val LightText = Color(0xFF2A1A4A)
    val LightMuted = Color(0xFF6B5A8E)

    // Night surfaces
    val NightBg = Color(0xFF1A1033)
    val NightCard = Color(0xFF2B1D52)
    val NightSurface = Color(0xFF231642)
    val NightElevated = Color(0xFF3A2A6B)
    val NightChip = Color(0xFF34255F)
    val NightMuted = Color(0xFFB3A6DB)

    // Pop colours (fills that carry ink text)
    val Sky = Color(0xFF22D3EE)
    val Pink = Color(0xFFFF4F9A)
    val Mint = Color(0xFF4ADE80)
    val Coral = Color(0xFFFF5C6C)
    val Sun = Color(0xFFFFD93D)
}

/** True while the Pixel style is on screen. Read by the colour, shape and progress shims. */
object PixelState {
    var active by mutableStateOf(false)
}

/** Steps instead of a smooth curve: 6 visible frames per transition. */
val PixelStepEasing = Easing { fraction -> (fraction * 6f).toInt() / 6f }

// ------------------------------------------------------------------- shape

/**
 * A rectangle whose corners are drawn as pixel stairs instead of arcs.
 *
 * It extends [CornerBasedShape], so it can stand in anywhere a rounded corner shape
 * can (Material [Shapes], `Modifier.clip`, `Modifier.border`, `copy(...)`).
 * Small radii become a single notch, medium radii a two-step stair and large radii
 * follow the circle profile with several steps. Every point snaps to a whole pixel.
 */
class PixelCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {

    constructor(all: CornerSize) : this(all, all, all, all)

    constructor(size: Dp) : this(CornerSize(size))

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize
    ): CornerBasedShape = PixelCornerShape(topStart, topEnd, bottomEnd, bottomStart)

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection
    ): Outline {
        if (topStart + topEnd + bottomEnd + bottomStart == 0f) {
            return Outline.Rectangle(size.toRect())
        }
        val ltr = layoutDirection == LayoutDirection.Ltr
        val topLeft = stairCorner(if (ltr) topStart else topEnd)
        val topRight = stairCorner(if (ltr) topEnd else topStart)
        val bottomRight = stairCorner(if (ltr) bottomEnd else bottomStart)
        val bottomLeft = stairCorner(if (ltr) bottomStart else bottomEnd)
        val w = size.width
        val h = size.height

        val path = Path()
        // Clockwise from the end of the top-left stair (= start of the top edge).
        val start = topLeft.last()
        path.moveTo(start.x, start.y)
        // Top-right: the stair list runs top-left -> bottom-right of a corner, so reverse it.
        for (pt in topRight.asReversed()) path.lineTo(w - pt.x, pt.y)
        for (pt in bottomRight) path.lineTo(w - pt.x, h - pt.y)
        for (pt in bottomLeft.asReversed()) path.lineTo(pt.x, h - pt.y)
        for (pt in topLeft) path.lineTo(pt.x, pt.y)
        path.close()
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean = other is PixelCornerShape && super.equals(other)

    override fun hashCode(): Int = super.hashCode() * 31 + 7

    override fun toString(): String =
        "PixelCornerShape(topStart=$topStart, topEnd=$topEnd, bottomEnd=$bottomEnd, bottomStart=$bottomStart)"
}

/**
 * Points of one top-left corner stair, from the left edge (0, r) to the top edge (r, 0).
 * Other corners mirror these points.
 */
private fun stairCorner(radius: Float): List<Offset> {
    val r = radius.roundToInt().toFloat()
    if (r < 6f) return listOf(Offset.Zero)
    val steps = (r / 12f).roundToInt().coerceIn(1, 6)
    if (steps == 1) {
        val n = (r / 2f).roundToInt().toFloat().coerceAtLeast(2f)
        return listOf(Offset(0f, n), Offset(n, n), Offset(n, 0f))
    }
    val pts = ArrayList<Offset>(steps * 2 + 2)
    pts += Offset(0f, r)
    for (i in 1..steps) {
        val yBottom = r - (i - 1) * r / steps
        val yTop = r - i * r / steps
        val rawInset = if (steps >= 4) {
            val dy = r - (yBottom + yTop) / 2f
            r - sqrt(max(0f, r * r - dy * dy))
        } else {
            i * r / steps
        }
        val inset = rawInset.roundToInt().toFloat()
        pts += Offset(inset, yBottom.roundToInt().toFloat())
        pts += Offset(inset, yTop.roundToInt().toFloat())
    }
    pts += Offset(r, 0f)
    return pts
}

/** Circle stand-in: a 50 % stair shape. */
val PixelCircleShape: Shape = PixelCornerShape(CornerSize(50))

/** Material component shapes for the Pixel style. */
val PixelShapes = Shapes(
    extraSmall = PixelCornerShape(4.dp),
    small = PixelCornerShape(6.dp),
    medium = PixelCornerShape(8.dp),
    large = PixelCornerShape(12.dp),
    extraLarge = PixelCornerShape(16.dp)
)

// -------------------------------------------------------------- typography

/**
 * Body font: Pixelify Sans (OFL). It is a variable font, so real weights are available
 * from Android 8 (minSdk 26 of this app).
 */
@OptIn(ExperimentalTextApi::class)
val PixelBodyFamily: FontFamily by lazy {
    fun variable(weight: FontWeight, axis: Int) = Font(
        R.font.pixelify_sans,
        weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(axis))
    )
    FontFamily(
        variable(FontWeight.Normal, 400),
        variable(FontWeight.Medium, 500),
        variable(FontWeight.SemiBold, 600),
        variable(FontWeight.Bold, 700),
        variable(FontWeight.ExtraBold, 700),
        variable(FontWeight.Black, 700)
    )
}

/**
 * Display font: Press Start 2P (OFL). Very wide and single weight, so it is only used for
 * large headings. Use it by hand for short labels and numbers; never for paragraphs.
 */
val PixelDisplayFamily: FontFamily by lazy {
    FontFamily(
        listOf(
            FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold,
            FontWeight.Bold, FontWeight.ExtraBold, FontWeight.Black
        ).map { Font(R.font.press_start_2p, it) }
    )
}

/**
 * Label and number font of the Neo tiles. Monospace in every other style, the pixel body
 * font in Pixel, so the many Neo label styles do not mix monospace into the pixel look.
 */
val NeoLabelFamily: FontFamily
    get() = if (PixelState.active) PixelBodyFamily else FontFamily.Monospace

private fun TextStyle.pixelBody(): TextStyle = copy(
    fontFamily = PixelBodyFamily,
    letterSpacing = 0.sp,
    fontSynthesis = FontSynthesis.None
)

private fun TextStyle.pixelDisplay(): TextStyle = copy(
    fontFamily = PixelDisplayFamily,
    // Press Start 2P is about 1.5x wider than a normal sans, so shrink it.
    fontSize = fontSize * 0.62f,
    lineHeight = lineHeight * 0.9f,
    letterSpacing = 0.sp,
    fontWeight = FontWeight.Normal,
    fontSynthesis = FontSynthesis.None
)

val PixelTypography: Typography by lazy {
    val t = Typography()
    Typography(
        displayLarge = t.displayLarge.pixelDisplay(),
        displayMedium = t.displayMedium.pixelDisplay(),
        displaySmall = t.displaySmall.pixelDisplay(),
        headlineLarge = t.headlineLarge.pixelDisplay(),
        headlineMedium = t.headlineMedium.pixelBody(),
        headlineSmall = t.headlineSmall.pixelBody(),
        titleLarge = t.titleLarge.pixelBody(),
        titleMedium = t.titleMedium.pixelBody(),
        titleSmall = t.titleSmall.pixelBody(),
        bodyLarge = t.bodyLarge.pixelBody(),
        bodyMedium = t.bodyMedium.pixelBody(),
        bodySmall = t.bodySmall.pixelBody(),
        labelLarge = t.labelLarge.pixelBody(),
        labelMedium = t.labelMedium.pixelBody(),
        labelSmall = t.labelSmall.pixelBody()
    )
}

// ---------------------------------------------------------------- progress

/**
 * Draws a determinate bar as chunky blocks (an "HP bar"). Called from the Neo progress
 * bar while Pixel is active; the track, border and shadow are drawn by the caller.
 */
internal fun DrawScope.drawPixelSegments(fraction: Float, fill: Color) {
    if (fraction <= 0f) return
    val gap = 2.dp.toPx()
    val segments = (size.width / 12.dp.toPx()).toInt().coerceIn(5, 24)
    val segmentWidth = (size.width - gap * (segments - 1)) / segments
    val lit = ceil(fraction.coerceIn(0f, 1f) * segments - 0.001f).toInt().coerceIn(1, segments)
    for (i in 0 until lit) {
        drawRect(
            color = fill,
            topLeft = Offset(i * (segmentWidth + gap), 0f),
            size = Size(segmentWidth, size.height)
        )
    }
}

// -------------------------------------------------------------- background

/**
 * Static sprinkle painted over the plain background: stars at night, clouds and a faint
 * dither by day. Solid colours only (no alpha), deterministic positions, no animation.
 */
@androidx.compose.runtime.Composable
fun PixelSky(p: SeriePalette, modifier: Modifier = Modifier) {
    val spots = remember {
        val rnd = java.util.Random(7L)
        List(44) { Triple(rnd.nextFloat(), rnd.nextFloat(), rnd.nextInt(4)) }
    }
    Canvas(modifier.fillMaxSize()) {
        val u = 4.dp.toPx()
        val cols = (size.width / u).toInt().coerceAtLeast(1)
        val rows = (size.height / u).toInt().coerceAtLeast(1)
        if (!p.isLight) {
            val palette = listOf(PixelColors.Cream, PixelColors.Sky, PixelColors.Pink, PixelColors.Sun)
            for ((fx, fy, kind) in spots) {
                val x = (fx * cols).toInt() * u
                val y = (fy * rows).toInt() * u
                val c = lerp(p.bg, palette[kind], 0.45f)
                drawRect(c, Offset(x, y), Size(u, u))
                if (kind == 0) {
                    // A few bigger "+" stars.
                    drawRect(c, Offset(x - u, y), Size(u, u))
                    drawRect(c, Offset(x + u, y), Size(u, u))
                    drawRect(c, Offset(x, y - u), Size(u, u))
                    drawRect(c, Offset(x, y + u), Size(u, u))
                }
            }
        } else {
            val cloud = lerp(p.bg, Color.White, 0.75f)
            val dots = lerp(p.bg, PixelColors.LightText, 0.07f)
            for ((fx, fy, kind) in spots) {
                val x = (fx * cols).toInt() * u
                val y = (fy * rows).toInt() * u
                if (kind == 0 && fy < 0.45f) {
                    // Pixel cloud: three stacked bars.
                    drawRect(cloud, Offset(x + u, y), Size(u * 3, u))
                    drawRect(cloud, Offset(x, y + u), Size(u * 5, u))
                    drawRect(cloud, Offset(x + u * 2, y + u * 2), Size(u * 3, u))
                } else {
                    drawRect(dots, Offset(x, y), Size(u, u))
                }
            }
        }
    }
}
