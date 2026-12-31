package com.seriee.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared loading rows for the Library tools (episode folder scan,
 * screenshot import, library health).
 *
 * Loading follows the active theme, in shape as well as colour — the
 * panel, bar and spinner are drawn per [ToolLoadingStyle]:
 * - **Metro**: square panel with a solid accent edge, square accent
 *   bar/spinner arc, light type. No rounding, border or shadow.
 * - **Cyber**: chamfered neon panel (the theme's own [cyberPanel]
 *   with HUD ticks and halo), chamfered neon bar, octagon spinner,
 *   uppercase monospace label. Glow disappears with the theme's
 *   effects switch / Reduce Transparency (`cyberEffects`).
 * - **Liquid Glass**: rounded translucent glass panel with the
 *   theme's specular sheen ([liquidGlass]), gradient pill bar.
 * - **Frost**: the matte glass member — same rounded glass panel but
 *   a flat, desaturated solid bar/spinner with no gradient or shine.
 * - **Neo-Brutalist**: thick-bordered panel with the hard offset
 *   shadow ([neoBrutalist]), thick bordered bar, bold type.
 * - **Classic / Custom**: rounded palette card, AA-safe
 *   `primaryForeground` bar/spinner on the `chip` track.
 *
 * Custom background photo: panel and track colours get the same
 * alpha floor as popup containers ([popupContainerColor] / a 0.92
 * composite over `bg`), so the loading banner stays readable and
 * consistent over the photo instead of going near-transparent at low
 * surface opacity; text tokens are already re-judged against the
 * scrimmed photo by the palette itself. High contrast stays opaque.
 * Reduce Transparency flattens the palette first (`opaque()`), so
 * glass/chamfer glow switch off with the rest of the theme.
 *
 * Reduce Motion: the spinner arc is frozen (no rotation) and the bar
 * jumps straight to its fraction instead of tweening; the stage and
 * count are still announced.
 *
 * TalkBack: the whole row is one merged live region. The determinate
 * form also exposes a real [ProgressBarRangeInfo] (done out of total)
 * instead of leaving the bar as an unlabelled graphic, and the
 * indeterminate form announces its stage label politely when it
 * appears or changes. The inner indicators clear their own semantics
 * so nothing is announced twice (and a frozen Reduce-Motion arc can
 * never announce a fake percentage).
 */

/** Which theme family the loading shapes follow, from palette flags. */
internal enum class ToolLoadingStyle {
    Metro, Cyber, NeoBrutalist, LiquidGlass, FrostGlass, Classic
}

internal fun toolLoadingStyle(p: SeriePalette): ToolLoadingStyle = when {
    p.isMetro -> ToolLoadingStyle.Metro
    p.isCyber -> ToolLoadingStyle.Cyber
    p.isNeoBrutalist -> ToolLoadingStyle.NeoBrutalist
    p.isLiquidGlass -> ToolLoadingStyle.LiquidGlass
    // Frost is the matte member of the glass family (isGlass without
    // the liquid lens/sheen treatment).
    p.isGlass -> ToolLoadingStyle.FrostGlass
    else -> ToolLoadingStyle.Classic
}

/**
 * Panel/bar silhouette per style. Metro and Cyber are explicit
 * (square / asymmetric chamfer) rather than relying only on the
 * package shape shims, so the shape is right wherever the palette
 * came from; the rounded shapes still pass through the shims.
 */
internal fun toolLoadingShape(style: ToolLoadingStyle): Shape = when (style) {
    ToolLoadingStyle.Metro -> RectangleShape
    ToolLoadingStyle.Cyber -> CutCornerShape(
        topStart = 10.dp, topEnd = 0.dp, bottomEnd = 10.dp, bottomStart = 0.dp
    )
    ToolLoadingStyle.NeoBrutalist -> RoundedCornerShape(8.dp)
    ToolLoadingStyle.LiquidGlass, ToolLoadingStyle.FrostGlass -> RoundedCornerShape(18.dp)
    ToolLoadingStyle.Classic -> RoundedCornerShape(14.dp)
}

/** Bar fill colour per style (Liquid draws a gradient over this). */
internal fun toolLoadingBarColor(p: SeriePalette): Color = when (toolLoadingStyle(p)) {
    // Metro/Cyber/Neo fills are the theme's solid accent/tone slabs.
    ToolLoadingStyle.Metro, ToolLoadingStyle.Cyber, ToolLoadingStyle.NeoBrutalist -> p.primary
    ToolLoadingStyle.LiquidGlass -> p.primary
    // Frost matte + Classic: AA-safe foreground token, no shine.
    ToolLoadingStyle.FrostGlass, ToolLoadingStyle.Classic -> p.primaryForeground
}

/**
 * Track colour with a custom-background alpha floor: at low surface
 * opacity the raw `chip` token can almost vanish over a bright photo
 * region, so it is floored/composited exactly like popup containers.
 */
internal fun toolLoadingTrackColor(p: SeriePalette): Color {
    if (!p.hasBackdropPhoto && !p.isGlass) return p.chip
    return p.chip.copy(alpha = maxOf(p.chip.alpha, 0.92f))
        .compositeOver(p.bg.copy(alpha = 1f))
}

/** Fraction for a determinate bar, safe for empty/overrun totals. */
internal fun toolProgressFraction(done: Int, total: Int): Float =
    if (total <= 0) 0f else (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)

/** Themed banner surface behind a loading row. */
private fun Modifier.toolLoadingPanel(p: SeriePalette): Modifier {
    val style = toolLoadingStyle(p)
    val shape = toolLoadingShape(style)
    // Opaque-enough fill for the solid styles, custom photo or not.
    val solidFill = p.card.copy(alpha = maxOf(p.card.alpha, 0.92f))
        .compositeOver(p.bg.copy(alpha = 1f))
    return when (style) {
        ToolLoadingStyle.Metro -> this
            .background(p.surface.copy(alpha = maxOf(p.surface.alpha, 0.92f))
                .compositeOver(p.bg.copy(alpha = 1f)))
            .drawBehind {
                // Solid accent edge: the Metro tile cue, square corners.
                drawRect(color = p.primary, size = Size(4.dp.toPx(), size.height))
            }
        ToolLoadingStyle.Cyber -> this.cyberPanel(
            p = p, shape = shape, fill = solidFill, elevated = true
        )
        ToolLoadingStyle.NeoBrutalist -> this.neoBrutalist(
            backgroundColor = solidFill.copy(alpha = 1f),
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp
        )
        ToolLoadingStyle.LiquidGlass, ToolLoadingStyle.FrostGlass,
        ToolLoadingStyle.Classic -> this.liquidGlass(
            shape = shape,
            // With a custom photo, the floored popup colour keeps the
            // banner consistent; otherwise the theme's own glass tint
            // (strong sheen for Liquid, matte for Frost) applies.
            tint = if (p.hasBackdropPhoto) p.popupContainerColor() else null,
            elevated = p.isGlass
        )
    }
}

@Composable
private fun ToolLoadingLabel(label: String, p: SeriePalette) {
    val style = toolLoadingStyle(p)
    Text(
        text = if (style == ToolLoadingStyle.Cyber) label.uppercase() else label,
        color = p.text,
        fontSize = 13.sp,
        fontFamily = if (style == ToolLoadingStyle.Cyber) {
            FontFamily.Monospace
        } else {
            FontFamily.Default
        },
        fontWeight = when (style) {
            ToolLoadingStyle.Metro -> FontWeight.Light
            ToolLoadingStyle.NeoBrutalist, ToolLoadingStyle.Cyber -> FontWeight.Bold
            else -> FontWeight.Normal
        },
        letterSpacing = if (style == ToolLoadingStyle.Cyber) 1.2.sp else 0.sp,
    )
}

@Composable
internal fun ToolDeterminateProgress(
    label: String,
    done: Int,
    total: Int,
    modifier: Modifier = Modifier,
    showCount: Boolean = true,
) {
    val p = LocalPalette.current
    val safeTotal = total.coerceAtLeast(0)
    val safeDone = done.coerceIn(0, safeTotal)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .toolLoadingPanel(p)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = if (showCount) "$label $safeDone / $safeTotal" else label
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = safeDone.toFloat(),
                    range = 0f..safeTotal.toFloat().coerceAtLeast(1f),
                )
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ToolLoadingLabel(label, p)
            if (showCount) Text(
                "$safeDone / $safeTotal",
                color = p.muted,
                fontSize = 13.sp,
                fontFamily = if (toolLoadingStyle(p) == ToolLoadingStyle.Cyber) {
                    FontFamily.Monospace
                } else {
                    FontFamily.Default
                },
                fontWeight = FontWeight.Bold,
            )
        }
        ToolLoadingBar(
            fraction = toolProgressFraction(safeDone, safeTotal),
            p = p,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun ToolLoadingBar(fraction: Float, p: SeriePalette, modifier: Modifier = Modifier) {
    val style = toolLoadingStyle(p)
    val reduceMotion = LocalReduceMotion.current
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 300),
        label = "toolLoadingBarFraction",
    )
    val barHeight = when (style) {
        ToolLoadingStyle.NeoBrutalist -> 14.dp
        ToolLoadingStyle.Cyber, ToolLoadingStyle.LiquidGlass,
        ToolLoadingStyle.FrostGlass -> 10.dp
        ToolLoadingStyle.Metro, ToolLoadingStyle.Classic -> 8.dp
    }
    val trackShape = when (style) {
        ToolLoadingStyle.Metro -> RectangleShape
        ToolLoadingStyle.Cyber -> CutCornerShape(
            topStart = 5.dp, topEnd = 0.dp, bottomEnd = 5.dp, bottomStart = 0.dp
        )
        ToolLoadingStyle.NeoBrutalist -> RoundedCornerShape(4.dp)
        else -> RoundedCornerShape(50)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(trackShape)
            .background(toolLoadingTrackColor(p))
            .then(
                if (style == ToolLoadingStyle.NeoBrutalist) {
                    Modifier.border(2.5.dp, p.border, trackShape)
                } else {
                    Modifier
                }
            )
            .drawBehind {
                // Cyber neon halo, only while theme effects are on.
                if (style == ToolLoadingStyle.Cyber && p.cyberEffects && !p.isLight) {
                    drawRect(
                        color = p.accent.copy(alpha = 0.18f),
                        topLeft = Offset(0f, -3.dp.toPx()),
                        size = Size(size.width * animatedFraction, size.height + 6.dp.toPx())
                    )
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedFraction)
                .fillMaxHeight()
                .then(
                    if (style == ToolLoadingStyle.LiquidGlass) {
                        Modifier.background(
                            Brush.horizontalGradient(
                                listOf(
                                    p.primaryGradientFill.copy(alpha = 0.85f),
                                    p.accentGradientFill.copy(alpha = 0.85f)
                                )
                            )
                        )
                    } else {
                        Modifier.background(toolLoadingBarColor(p))
                    }
                )
                .drawBehind {
                    // Liquid specular top edge; Frost stays matte.
                    if (style == ToolLoadingStyle.LiquidGlass) {
                        drawRect(
                            color = Color.White.copy(alpha = if (p.isLight) 0.55f else 0.35f),
                            size = Size(size.width, 2.dp.toPx())
                        )
                    }
                }
        )
    }
}

@Composable
internal fun ToolIndeterminateProgress(
    label: String,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    val p = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toolLoadingPanel(p)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = label
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ToolLoadingSpinner(
            p = p,
            modifier = Modifier
                .size(if (small) 18.dp else 24.dp)
                .clearAndSetSemantics {},
        )
        ToolLoadingLabel(label, p)
    }
}

/**
 * Themed spinner: square arc (Metro), octagon ring + neon arc
 * (Cyber), thick bordered arc (Neo), gradient arc (Liquid), matte
 * arc (Frost), AA arc (Classic). Frozen under Reduce Motion.
 */
@Composable
private fun ToolLoadingSpinner(p: SeriePalette, modifier: Modifier = Modifier) {
    val style = toolLoadingStyle(p)
    val reduceMotion = LocalReduceMotion.current
    val rotation = if (reduceMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "toolLoadingSpinner")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "toolLoadingSpinnerRotation",
        )
        animated
    }
    val track = toolLoadingTrackColor(p)
    val fill = toolLoadingBarColor(p)
    Canvas(modifier = modifier) {
        val strokeWidth = when (style) {
            ToolLoadingStyle.NeoBrutalist -> 4.dp.toPx()
            ToolLoadingStyle.Cyber, ToolLoadingStyle.Metro -> 3.dp.toPx()
            else -> 2.5.dp.toPx()
        }
        val inset = strokeWidth / 2f + 1.dp.toPx()
        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
        val topLeft = Offset(inset, inset)
        // Track ring in the theme's silhouette.
        when (style) {
            ToolLoadingStyle.Metro -> drawRect(
                color = track, topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokeWidth)
            )
            ToolLoadingStyle.Cyber -> {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = (size.minDimension / 2f) - inset
                val path = Path()
                for (i in 0 until 8) {
                    val angle = Math.toRadians((i * 45 - 90).toDouble())
                    val x = cx + (r * cos(angle)).toFloat()
                    val y = cy + (r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, color = track, style = Stroke(width = strokeWidth))
            }
            else -> drawArc(
                color = track, startAngle = 0f, sweepAngle = 360f,
                useCenter = false, topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokeWidth)
            )
        }
        // Active arc (frozen at a fixed sweep under Reduce Motion).
        val brush = if (style == ToolLoadingStyle.LiquidGlass) {
            Brush.sweepGradient(
                listOf(p.primaryGradientFill, p.accentGradientFill, p.primaryGradientFill)
            )
        } else {
            null
        }
        val cap = when (style) {
            ToolLoadingStyle.Metro, ToolLoadingStyle.Cyber,
            ToolLoadingStyle.NeoBrutalist -> StrokeCap.Square
            else -> StrokeCap.Round
        }
        if (brush != null) {
            drawArc(
                brush = brush, startAngle = rotation - 90f, sweepAngle = 270f,
                useCenter = false, topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokeWidth, cap = cap)
            )
        } else {
            drawArc(
                color = fill, startAngle = rotation - 90f, sweepAngle = 270f,
                useCenter = false, topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokeWidth, cap = cap)
            )
        }
        if (style == ToolLoadingStyle.NeoBrutalist) {
            drawArc(
                color = p.border, startAngle = 0f, sweepAngle = 360f,
                useCenter = false, topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}
