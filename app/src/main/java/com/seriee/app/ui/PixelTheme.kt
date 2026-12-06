package com.seriee.app.ui

import androidx.compose.animation.core.Easing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.WatchStatus
import kotlin.math.round
import kotlin.random.Random
import kotlinx.coroutines.delay

/*
 * Pixel: the cheerful retro-game look.
 *
 * Everything is built on a hard pixel grid (1 px-art = 4 dp): stair-step
 * corners, thick outlines, hard offset shadows with no blur, a 1-px bevel,
 * saturated colours and pixel fonts. No gradients, no glass, no soft
 * shadows, no translucent component edges — every surface is flat and
 * definite. The two bundled fonts are OFL-licensed (Press Start 2P for
 * display text, Pixelify Sans for body text).
 */

/** Selectable accents, mirroring [MetroAccent]. Pink is the default. */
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
        fun fromName(name: String?): PixelAccent =
            entries.firstOrNull { it.name == name } ?: Pink
    }
}

/** The active Pixel accent as snapshot state, like [MetroColors]. */
object PixelColors {
    private val accentState = mutableStateOf(PixelAccent.Pink.color)
    val accent: Color get() = accentState.value
    fun setAccent(accent: PixelAccent) {
        accentState.value = accent.color
    }
}

/** True while the Pixel style is on screen; read by the shape shims. */
object PixelState {
    var active by mutableStateOf(false)
}

/**
 * Max-contrast text on an accent fill. The shared contrastOn() flips to
 * white below a 0.55 luminance, which reads under 4.5:1 on six of the eight
 * Pixel accents — dark ink wins on all of them, but compute it so a future
 * accent stays honest.
 */
internal fun pixelOnAccent(accent: Color): Color {
    val dark = Color(0xFF0F172A)
    return if (contrastRatio(accent, Color.White) > contrastRatio(accent, dark)) Color.White else dark
}

/** The stair-step size in px, clamped so tiny shapes keep a 1 px step. */
internal fun pixelStepPx(step: Dp, size: Size, density: Density): Float {
    val raw = with(density) { step.toPx() }
    return round(minOf(raw, size.minDimension / 4f)).coerceAtLeast(1f)
}

/**
 * A stair-step corner: each corner climbs two pixel steps instead of
 * rounding. The step is clamped so tiny shapes keep at least a 1 px step.
 */
class PixelShape(private val step: Dp = 4.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val s = pixelStepPx(step, size, density)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(2 * s, 0f)
            lineTo(w - 2 * s, 0f); lineTo(w - 2 * s, s); lineTo(w - s, s); lineTo(w - s, 2 * s); lineTo(w, 2 * s)
            lineTo(w, h - 2 * s); lineTo(w - s, h - 2 * s); lineTo(w - s, h - s); lineTo(w - 2 * s, h - s); lineTo(w - 2 * s, h)
            lineTo(2 * s, h); lineTo(2 * s, h - s); lineTo(s, h - s); lineTo(s, h - 2 * s); lineTo(0f, h - 2 * s)
            lineTo(0f, 2 * s); lineTo(s, 2 * s); lineTo(s, s); lineTo(2 * s, s)
            close()
        }
        return Outline.Generic(path)
    }
}

/*
 * Material 3 Shapes only accept CornerBasedShape, which the stair-step
 * PixelShape is not — so the slots use CutCornerShape directly, exactly
 * what the shape shim returns while Pixel is active. A val built through
 * the shim would freeze whatever it returned at first read (rounded,
 * before PixelState flips). The stair-step PixelShape itself stays on
 * pixelBox, clip and border, where a plain Shape is accepted.
 */
val PixelShapes: Shapes = Shapes(
    extraSmall = CutCornerShape(2.dp),
    small = CutCornerShape(2.dp),
    medium = CutCornerShape(4.dp),
    large = CutCornerShape(6.dp),
    extraLarge = CutCornerShape(6.dp)
)

/*
 * Pixel fonts. Neither face ships real weights, so every FontWeight maps
 * to the single file (the same trick MetroFontFamily uses for its weights).
 * This Compose version's Font() has no synthesis parameter, so there is
 * nothing to turn off — the single face is used as-is for every weight.
 */
val PixelDisplayFont: FontFamily = FontFamily(
    Font(R.font.press_start_2p, FontWeight.Light),
    Font(R.font.press_start_2p, FontWeight.Normal),
    Font(R.font.press_start_2p, FontWeight.Medium),
    Font(R.font.press_start_2p, FontWeight.SemiBold),
    Font(R.font.press_start_2p, FontWeight.Bold),
    Font(R.font.press_start_2p, FontWeight.ExtraBold)
)

val PixelBodyFont: FontFamily = FontFamily(
    Font(R.font.pixelify_sans, FontWeight.Light),
    Font(R.font.pixelify_sans, FontWeight.Normal),
    Font(R.font.pixelify_sans, FontWeight.Medium),
    Font(R.font.pixelify_sans, FontWeight.SemiBold),
    Font(R.font.pixelify_sans, FontWeight.Bold),
    Font(R.font.pixelify_sans, FontWeight.ExtraBold)
)

/** Press Start 2P is wide: display styles shrink to ~0.68x with looser leading. */
private fun TextStyle.pixelDisplay(): TextStyle = copy(
    fontFamily = PixelDisplayFont,
    fontSize = if (fontSize.isSp) fontSize * 0.68f else fontSize,
    lineHeight = if (lineHeight.isSp) lineHeight * 0.68f * 1.4f else lineHeight,
    letterSpacing = 0.5.sp
)

private fun TextStyle.pixelBody(): TextStyle = copy(
    fontFamily = PixelBodyFont,
    letterSpacing = 0.sp
)

val PixelTypography: Typography = Typography().let { base ->
    Typography(
        displayLarge = base.displayLarge.pixelDisplay(),
        displayMedium = base.displayMedium.pixelDisplay(),
        displaySmall = base.displaySmall.pixelDisplay(),
        headlineLarge = base.headlineLarge.pixelDisplay(),
        headlineMedium = base.headlineMedium.pixelDisplay(),
        headlineSmall = base.headlineSmall.pixelDisplay(),
        titleLarge = base.titleLarge.pixelDisplay(),
        titleMedium = base.titleMedium.pixelDisplay(),
        titleSmall = base.titleSmall.pixelDisplay(),
        bodyLarge = base.bodyLarge.pixelBody(),
        bodyMedium = base.bodyMedium.pixelBody(),
        bodySmall = base.bodySmall.pixelBody(),
        labelLarge = base.labelLarge.pixelDisplay(),
        labelMedium = base.labelMedium.pixelDisplay(),
        labelSmall = base.labelSmall.pixelDisplay()
    )
}

/** Complete Material 3 scheme so stock components never fall back to purple. */
internal fun pixelColorScheme(p: SeriePalette): ColorScheme {
    val onDanger = Color.White
    return if (p.isLight) {
        lightColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = p.accent,
            onPrimaryContainer = p.onAccent,
            secondary = p.accent,
            onSecondary = p.onAccent,
            secondaryContainer = p.chip,
            onSecondaryContainer = p.text,
            tertiary = p.info,
            onTertiary = Color.White,
            background = p.bg,
            onBackground = p.text,
            surface = p.bg,
            onSurface = p.text,
            surfaceVariant = p.chip,
            onSurfaceVariant = p.muted,
            surfaceTint = Color.Transparent,
            outline = p.muted,
            outlineVariant = p.chip,
            error = p.danger,
            onError = onDanger,
            errorContainer = p.danger,
            onErrorContainer = onDanger,
            inverseSurface = Color.Black,
            inverseOnSurface = Color.White,
            inversePrimary = p.accent,
            scrim = Color.Black,
            surfaceBright = p.bg,
            surfaceDim = p.surface,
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
            primaryContainer = p.accent,
            onPrimaryContainer = p.onAccent,
            secondary = p.accent,
            onSecondary = p.onAccent,
            secondaryContainer = p.chip,
            onSecondaryContainer = p.text,
            tertiary = p.info,
            onTertiary = Color.White,
            background = p.bg,
            onBackground = p.text,
            surface = p.bg,
            onSurface = p.text,
            surfaceVariant = p.chip,
            onSurfaceVariant = p.muted,
            surfaceTint = Color.Transparent,
            outline = p.muted,
            outlineVariant = p.chip,
            error = p.danger,
            onError = onDanger,
            errorContainer = p.danger,
            onErrorContainer = onDanger,
            inverseSurface = Color.Black,
            inverseOnSurface = Color.White,
            inversePrimary = p.accent,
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
}

/**
 * The pixel box: flat fill, thick outline, a hard offset shadow and a
 * 1-px bevel (light top-left, dark bottom-right). Pressing shifts the
 * content onto its shadow, like [neoBrutalist]'s press physics.
 */
fun Modifier.pixelBox(
    fill: Color,
    border: Color,
    shadow: Color = border,
    step: Dp = 4.dp,
    borderWidth: Dp = 3.dp,
    shadowOffset: Dp = 4.dp,
    pressed: Boolean = false
): Modifier {
    val shape = PixelShape(step)
    val off = if (pressed) 0.dp else shadowOffset
    return this
        .padding(end = shadowOffset, bottom = shadowOffset)
        .offset(x = if (pressed) shadowOffset else 0.dp, y = if (pressed) shadowOffset else 0.dp)
        .drawBehind {
            val o = off.toPx()
            // The outline is built here, where `this` is the DrawScope
            // (a Density). Inside translate it would be the Path.
            val outline = shape.createOutline(size, layoutDirection, this)
            translate(o, o) {
                // drawOutline is not available in this Compose version, and
                // Path has no addOutline: draw the outline's own path.
                if (outline is Outline.Generic) {
                    drawPath(outline.path, color = shadow)
                }
            }
        }
        .clip(shape)
        .background(fill)
        .drawWithContent {
            drawContent()
            val b = 2.dp.toPx()
            val inset = 2 * step.toPx()
            val bw = borderWidth.toPx()
            // Bevel: fixed alphas over a solid fill still read as flat pixels.
            drawRect(
                Color.White.copy(alpha = 0.28f),
                topLeft = Offset(inset, bw),
                size = Size(size.width - 2 * inset, b)
            )
            drawRect(
                Color.Black.copy(alpha = 0.18f),
                topLeft = Offset(inset, size.height - bw - b),
                size = Size(size.width - 2 * inset, b)
            )
        }
        .border(borderWidth, border, shape)
}

/** A blocky HP-bar progress: segmented fill inside a thick outline. */
@Composable
internal fun PixelProgressBar(
    fraction: Float,
    fill: Color,
    track: Color,
    border: Color,
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    segments: Int = 10
) {
    Canvas(modifier.fillMaxWidth().height(height)) {
        val bw = 3.dp.toPx()
        val gap = 2.dp.toPx()
        drawRect(border, size = size)
        drawRect(track, topLeft = Offset(bw, bw), size = Size(size.width - 2 * bw, size.height - 2 * bw))
        val innerW = size.width - 2 * bw - gap * (segments + 1)
        val segW = innerW / segments
        val filled = (fraction.coerceIn(0f, 1f) * segments).toInt()
        repeat(filled) { i ->
            drawRect(
                fill,
                topLeft = Offset(bw + gap + i * (segW + gap), bw + gap),
                size = Size(segW, size.height - 2 * (bw + gap))
            )
        }
    }
}

/** Fixed per-status colours, used by tags and chips only in the Pixel style. */
internal fun pixelStatusColor(status: WatchStatus, isLight: Boolean): Color = when (status) {
    WatchStatus.Watching -> if (isLight) Color(0xFF2563EB) else Color(0xFF4DB8FF)
    WatchStatus.Completed -> if (isLight) Color(0xFF12B45A) else Color(0xFF5CFF8F)
    WatchStatus.PlanToWatch -> if (isLight) Color(0xFFF5A300) else Color(0xFFFFD93D)
    WatchStatus.ComingSoon -> Color(0xFF9B5CFF)
    WatchStatus.OnHold -> if (isLight) Color(0xFFFF7A1A) else Color(0xFFFF9F43)
    WatchStatus.Dropped -> if (isLight) Color(0xFFE5383B) else Color(0xFFFF5C6C)
}

/** Stepped motion: six hard steps, no smooth interpolation. */
val pixelStepEasing: Easing = Easing { f -> (f * 6).toInt() / 6f }

/**
 * The Pixel backdrop. Night: deterministic twinkling stars over the void.
 * Light: a faint two-tone dither with drifting pixel clouds. The phase
 * only advances while motion is allowed (Reduce motion keeps it still).
 */
@Composable
internal fun PixelBackground(p: SeriePalette, modifier: Modifier = Modifier) {
    val reduceMotion = LocalReduceMotion.current
    var phase by remember { mutableIntStateOf(0) }
    if (!reduceMotion) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(600)
                phase++
            }
        }
    }
    Box(modifier.fillMaxSize().background(p.bg)) {
        Canvas(Modifier.fillMaxSize()) {
            val cell = 4.dp.toPx()
            val rnd = Random(7)
            if (!p.isLight) {
                val starColors = listOf(
                    Color(0xFFFFF4D6), Color(0xFF22D3EE), Color(0xFFFF4F9A), Color(0xFFFFD93D)
                )
                repeat(46) { i ->
                    val x = rnd.nextFloat() * size.width
                    val y = rnd.nextFloat() * size.height
                    val big = rnd.nextFloat() < 0.3f
                    val col = starColors[rnd.nextInt(starColors.size)]
                    val alpha = if (i % 2 == phase % 2) 1f else 0.3f
                    val s = cell * (if (big) 2 else 1)
                    drawRect(col.copy(alpha = alpha), topLeft = Offset(x, y), size = Size(s, s))
                }
            } else {
                // Dither: an 8 dp checker of bg and a 3%-darker bg.
                val dither = Color(0xFFF5E7C8)
                val stepPx = 8.dp.toPx()
                var row = 0
                var y = 0f
                while (y < size.height) {
                    var x = if (row % 2 == 0) 0f else stepPx
                    while (x < size.width) {
                        drawRect(dither, topLeft = Offset(x, y), size = Size(stepPx, stepPx))
                        x += 2 * stepPx
                    }
                    y += stepPx
                    row++
                }
                // Drifting pixel clouds near the top.
                val drift = (phase % 24) * cell
                val cloud = Color.White
                fun cloudAt(baseX: Float, baseY: Float, scale: Float) {
                    val u = cell * scale
                    val spans = listOf(1f to 4f, 0f to 6f, 1f to 5f)
                    spans.forEachIndexed { r, (from, to) ->
                        val cx = baseX + drift + from * u
                        val w = (to - from) * u
                        val wrapped = if (cx > size.width) cx - size.width - 6 * u else cx
                        drawRect(cloud, topLeft = Offset(wrapped, baseY + r * u), size = Size(w, u))
                    }
                }
                cloudAt(size.width * 0.08f, size.height * 0.05f, 2f)
                cloudAt(size.width * 0.55f, size.height * 0.11f, 1.5f)
                cloudAt(size.width * 0.78f, size.height * 0.03f, 1f)
            }
        }
    }
}

/**
 * Mungkis as a pixel sprite: the same peeking cat over its plank, drawn
 * cell by cell on a 24x20 grid (no vector paths, no smoothing).
 */
@Composable
internal fun PixelMascotSprite(modifier: Modifier = Modifier) {
    val fur = Color(0xFFC9BBA7)
    val furDark = Color(0xFF6B5D4F)
    val cream = Color(0xFFEFE6D8)
    val pink = Color(0xFFF2A0B5)
    val wood = Color(0xFFB07B4F)
    val woodDark = Color(0xFF7C4F2A)
    val eye = Color(0xFF2A2320)
    Canvas(modifier) {
        val cell = size.width / 24f
        fun rect(c0: Int, r0: Int, w: Int, h: Int, color: Color) {
            drawRect(
                color,
                topLeft = Offset(c0 * cell, r0 * cell),
                size = Size(w * cell, h * cell)
            )
        }
        // Ears (stepped triangles) with pink inners.
        rect(3, 2, 4, 1, fur); rect(3, 3, 5, 1, fur); rect(2, 4, 6, 1, fur)
        rect(17, 2, 4, 1, fur); rect(16, 3, 5, 1, fur); rect(16, 4, 6, 1, fur)
        rect(4, 3, 2, 1, pink); rect(18, 3, 2, 1, pink)
        // Head.
        rect(3, 5, 18, 9, fur)
        rect(2, 6, 20, 7, fur)
        // Forehead and cheek stripes.
        rect(7, 5, 2, 2, furDark); rect(11, 5, 2, 2, furDark); rect(15, 5, 2, 2, furDark)
        rect(2, 10, 2, 1, furDark); rect(20, 10, 2, 1, furDark)
        // Eyes: white, dark pupil, one glint cell.
        rect(6, 8, 3, 4, Color.White); rect(7, 9, 2, 3, eye); rect(7, 9, 1, 1, Color.White)
        rect(15, 8, 3, 4, Color.White); rect(15, 9, 2, 3, eye); rect(15, 9, 1, 1, Color.White)
        // Muzzle, nose, mouth.
        rect(9, 12, 6, 2, cream)
        rect(11, 12, 2, 1, pink)
        rect(11, 14, 2, 1, furDark)
        // Whiskers.
        rect(0, 11, 2, 1, furDark); rect(22, 11, 2, 1, furDark)
        // Paws draped over the plank.
        rect(5, 14, 3, 3, fur); rect(16, 14, 3, 3, fur)
        rect(6, 16, 1, 1, furDark); rect(17, 16, 1, 1, furDark)
        // Plank.
        rect(0, 15, 24, 1, woodDark)
        rect(0, 16, 24, 4, wood)
        rect(3, 17, 4, 1, woodDark); rect(14, 18, 5, 1, woodDark); rect(20, 17, 3, 1, woodDark)
    }
}
