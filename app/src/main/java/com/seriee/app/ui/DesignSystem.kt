package com.seriee.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.data.WatchStatus
import com.seriee.app.ui.lens.LensStyle
import com.seriee.app.ui.lens.LensSupported
import com.seriee.app.ui.lens.LocalLensBackdrop
import com.seriee.app.ui.lens.liquidLens

object SerieeType {
    val display = androidx.compose.ui.text.TextStyle(
        fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp
    )
    val title = androidx.compose.ui.text.TextStyle(
        fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp
    )
    val section = androidx.compose.ui.text.TextStyle(
        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp
    )
    val body = androidx.compose.ui.text.TextStyle(
        fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp
    )
    val label = androidx.compose.ui.text.TextStyle(
        fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp
    )
    val caption = androidx.compose.ui.text.TextStyle(
        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp
    )
}

/**
 * Shared corner tokens. They are getters, not stored values, so each read goes
 * through [RoundedCornerShape] and picks up Metro's square corners.
 */
object SerieeShape {
    val pill get() = RoundedCornerShape(50)
    val chip get() = RoundedCornerShape(14.dp)
    val field get() = RoundedCornerShape(16.dp)
    val card get() = RoundedCornerShape(22.dp)
    val sheet get() = RoundedCornerShape(28.dp)
}

object SerieeSpace {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

/**
 * Vetro P1b: spring-physics motion tokens converted from SwiftUI's
 * response/damping pairs (Vetro "Echoic" iOS motion guidebook). Springs
 * replace fixed-duration tweens for interactive motion so animations settle
 * naturally and can be interrupted mid-flight without a visible restart.
 */
object MotionTokens {
    /** Default interactive spring (SwiftUI response 0.55, damping 0.825). */
    val Standard = spring<Float>(dampingRatio = 0.825f, stiffness = 130.5f)

    /** Card-to-detail hero transitions (response 0.50, damping 0.70). */
    val HeroCard = spring<Float>(dampingRatio = 0.70f, stiffness = 157.9f)

    /** Button/row presses (response 0.20, damping 0.60). */
    val Press = spring<Float>(dampingRatio = 0.60f, stiffness = 987f)

    /** Bottom-sheet presentation (practical token, all sources agree). */
    val SheetPresent = spring<Float>(dampingRatio = 0.86f, stiffness = 380f)

    /** Dropdown/context menus with a light overshoot. */
    val MenuPop = spring<Float>(dampingRatio = 0.62f, stiffness = 500f)

    /** Rubber-band overscroll return: critically damped, no bounce. */
    val OverscrollReturn = spring<Float>(dampingRatio = 1.0f, stiffness = 400f)

    /** Popup dialogs. */
    val DialogPop = spring<Float>(dampingRatio = 0.75f, stiffness = 500f)

    fun <T> standard(): SpringSpec<T> = spring(dampingRatio = 0.825f, stiffness = 130.5f)
    fun <T> heroCard(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 157.9f)
    fun <T> sheetPresent(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 380f)
    fun <T> dialogPop(): SpringSpec<T> = spring(dampingRatio = 0.75f, stiffness = 500f)
}

object SerieeMotion {
    const val quick = 160
    const val standard = 240
    const val emphasized = 320

    val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    val SnappySpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 520f
    )
    /** Vetro P1b: the shared smooth spring is now the Echoic standard spring. */
    val SmoothSpring = MotionTokens.Standard

    /** Placement spring for Lazy list item moves: same physics as the standard
     *  token, but typed for IntOffset as Modifier.animateItem requires. */
    val PlacementSpring = MotionTokens.standard<IntOffset>()
    val SleekSpring = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = 420f
    )

    /** Exit easing: gentle acceleration away, the counterpart of EaseOutExpo. */
    val EaseIn = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)

    /** Vetro P1b: tactile press/release now uses the Echoic press spring. */
    val PressSpring = MotionTokens.Press

    /** The one enter spec for sheets, dialogs and content: 380ms ease-out-expo. */
    fun <T> enterTween(): TweenSpec<T> = tween(durationMillis = 380, easing = EaseOutExpo)

    /** The one exit spec: shorter, ease-in, never lingering. */
    fun <T> exitTween(): TweenSpec<T> = tween(durationMillis = 200, easing = EaseIn)
}

/**
 * Reduce Motion gate for animation specs (#183): with the setting on, every
 * spec routed through here collapses to [snap], so state changes land
 * instantly instead of animating. The pure form exists for non-composable
 * lambdas (e.g. AnimatedContent transitionSpec) that capture the flag first;
 * [motionSpec] is the composable convenience used at call sites.
 */
internal fun <T> motionSpecOrSnap(
    reduceMotion: Boolean,
    spec: FiniteAnimationSpec<T>
): FiniteAnimationSpec<T> = if (reduceMotion) snap() else spec

@Composable
internal fun <T> motionSpec(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
    motionSpecOrSnap(LocalReduceMotion.current, spec)

/**
 * Indeterminate progress that stops moving under Reduce Motion: the Material
 * indicators spin/sweep forever, so the reduced form is the same indicator
 * frozen as a static determinate arc/bar (mirroring Cyber's static variant).
 */
@Composable
internal fun SerieeCircularProgress(
    modifier: Modifier = Modifier,
    color: Color? = null,
    strokeWidth: Dp? = null
) {
    if (LocalReduceMotion.current) {
        CircularProgressIndicator(
            progress = { 0.75f },
            // Static arc only: a determinate 0.75 would make TalkBack
            // announce a fake "75%" for indeterminate loading (#343).
            modifier = modifier.clearAndSetSemantics {},
            color = color ?: androidx.compose.material3.MaterialTheme.colorScheme.primary,
            strokeWidth = strokeWidth ?: 4.dp
        )
    } else if (color != null && strokeWidth != null) {
        CircularProgressIndicator(modifier = modifier, color = color, strokeWidth = strokeWidth)
    } else {
        CircularProgressIndicator(modifier = modifier)
    }
}

@Composable
internal fun SerieeLinearProgress(
    modifier: Modifier = Modifier,
    color: Color,
    trackColor: Color
) {
    if (LocalReduceMotion.current) {
        LinearProgressIndicator(
            progress = { 0.5f },
            modifier = modifier.clearAndSetSemantics {},
            color = color,
            trackColor = trackColor
        )
    } else {
        LinearProgressIndicator(modifier = modifier, color = color, trackColor = trackColor)
    }
}

/**
 * Indeterminate loading bar in the active theme's own form: Neo-Brutalist
 * thick-bordered sliding block, Cyber neon cells, Metro flat accent square
 * bar, Glass/Liquid/Frost and Classic rounded bar in palette tokens.
 * Every variant stops moving under Reduce Motion (the Neo/Cyber bars and
 * [SerieeLinearProgress] each freeze their own animation), and colours come
 * from the palette so a custom background photo stays consistent — glass
 * tracks are translucent palette chips, the rest are the same opaque
 * surfaces the theme uses everywhere else.
 */
@Composable
internal fun SerieeThemedLinearProgress(
    modifier: Modifier = Modifier,
    fillColor: Color? = null,
    trackColor: Color? = null,
) {
    val p = LocalPalette.current
    when {
        p.isNeoBrutalist -> NeoBrutalistIndeterminateProgressBar(
            modifier = modifier,
            fillColor = fillColor ?: p.primary,
            trackColor = trackColor ?: p.chip
        )
        p.isCyber -> CyberIndeterminateProgressBar(
            modifier = modifier,
            fillColor = fillColor ?: p.primary,
            trackColor = trackColor ?: p.chip
        )
        p.isMetro -> SerieeLinearProgress(
            modifier = modifier.height(4.dp),
            color = fillColor ?: p.primary,
            trackColor = trackColor ?: p.chip
        )
        else -> SerieeLinearProgress(
            modifier = modifier
                .height(3.dp)
                .clip(RoundedCornerShape(50)),
            color = fillColor ?: p.primaryForeground,
            trackColor = trackColor ?: p.chip
        )
    }
}

/**
 * Uniform tactile press feedback: a slight scale-down while pressed, released
 * with the shared press spring. Draw-phase only (graphicsLayer), so it never
 * costs a re-layout.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = motionSpec(SerieeMotion.PressSpring),
        label = "pressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * One-shot staggered entrance for list/grid items: fades in while rising a
 * few dp, delayed by position (capped) so items cascade instead of popping.
 */
@Composable
fun Modifier.staggeredEntrance(index: Int): Modifier {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val spec = tween<Float>(
        durationMillis = 420,
        delayMillis = index.coerceAtMost(8) * 30,
        easing = SerieeMotion.EaseOutExpo
    )
    val reduceMotion = LocalReduceMotion.current
    val alpha by animateFloatAsState(
        targetValue = if (shown || reduceMotion) 1f else 0f,
        animationSpec = motionSpec(spec),
        label = "entranceAlpha"
    )
    val rise by animateFloatAsState(
        targetValue = if (shown || reduceMotion) 0f else 1f,
        animationSpec = motionSpec(spec),
        label = "entranceRise"
    )
    return this.graphicsLayer {
        this.alpha = alpha
        translationY = rise * 14.dp.toPx()
    }
}

/** Status colours shared by cards, badges and the detail sheet. */
@Composable
fun statusColor(status: WatchStatus): Color {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        return when (status) {
            WatchStatus.Watching -> NeoBrutalistColors.SkyBlue
            WatchStatus.Completed -> NeoBrutalistColors.Mint
            WatchStatus.PlanToWatch -> NeoBrutalistColors.OffWhite
            WatchStatus.ComingSoon -> NeoBrutalistColors.Yellow
            WatchStatus.OnHold -> NeoBrutalistColors.Pink
            WatchStatus.Dropped -> NeoBrutalistColors.CoralRed
        }
    }
    return when (status) {
        WatchStatus.Watching -> p.primary
        WatchStatus.Completed -> p.success
        WatchStatus.PlanToWatch -> p.muted
        WatchStatus.ComingSoon -> p.warning
        WatchStatus.OnHold -> p.reminder
        WatchStatus.Dropped -> p.danger
    }
}

/** AA text/icon variant of [statusColor] for labels on palette surfaces. */
@Composable
fun statusForegroundColor(status: WatchStatus): Color {
    val p = LocalPalette.current
    return accessibleForeground(statusColor(status), p.foregroundBackgrounds())
}

/** Specular highlight used on glass borders so they catch the light. */
private fun SeriePalette.specularColors(): List<Color> {
    val strong = if (isLight) 0.92f else 0.42f
    val soft = if (isLight) 0.50f else 0.14f
    return listOf(
        Color.White.copy(alpha = strong),
        Color.White.copy(alpha = 0.06f),
        Color.White.copy(alpha = soft)
    )
}

/**
 * Theme-aware outline: a brushed specular edge on glass styles, the palette
 * border everywhere else.
 */
fun Modifier.themedBorder(p: SeriePalette, shape: Shape, width: Dp = 1.dp): Modifier =
    border(
        width = if (p.isNeoBrutalist) 2.5.dp else width,
        brush = if (p.isGlass) Brush.linearGradient(p.specularColors()) else SolidColor(p.border),
        shape = shape
    )

/**
 * Pure Compose translucent glass surface for Frost/Liquid/Custom styles, or crisp
 * Neo-Brutalist offset-shadow surface when [SeriePalette.isNeoBrutalist] is active.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.liquidGlass(
    shape: Shape,
    tint: Color? = null,
    blurRadius: Dp = 18.dp,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 24.dp,
    chromaticAberration: Boolean = true,
    elevated: Boolean = false,
    withHighlight: Boolean = true,
    withBorder: Boolean = true,
    /**
     * Opt-in to the real AGSL lens on the Liquid style. Reserved for
     * floating chrome, the FAB, pills and small controls: a lens records
     * and blurs the backdrop per surface, so full-width cards (dozens on
     * screen, scrolling) use the translucent + sheen rendering below
     * instead. Ignored by every non-Liquid style.
     */
    lens: Boolean = false
): Modifier = composed {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        // Translucent tints (info/accentSoft/reminder washes) composite
        // over the card instead of being forced to a saturated solid —
        // the border + hard shadow carry the Neo look, not the fill.
        val bgColor = (tint ?: p.card).let {
            if (it.alpha < 0.99f) it.compositeOver(p.card) else it
        }
        return@composed this.neoBrutalist(
            backgroundColor = bgColor,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = if (withBorder) 2.5.dp else 0.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp
        )
    }

    // Cyber: every card, chip, button and field becomes a chamfered neon panel.
    // A caller tint (e.g. the primary CTA) is the panel fill, so a solid-accent
    // button turns into a glowing neon slab with no extra code at the call site.
    if (p.isCyber) {
        val fill = (tint ?: p.card).let { if (it.alpha < 0.999f) it.compositeOver(p.bg) else it }
        return@composed this.cyberPanel(
            p = p,
            shape = shape,
            fill = fill,
            elevated = elevated,
            withBorder = withBorder
        )
    }

    val resolvedTint = tint ?: if (p.isGlass) {
        if (p.isLight) Color.White.copy(alpha = 0.56f)
        else Color(0xFF0E1729).copy(alpha = 0.62f)
    } else {
        p.card
    }
    val surface = if (p.isGlass) resolvedTint.compositeOver(p.bg.copy(alpha = 0.35f)) else resolvedTint

    // Real liquid glass (API 33+): opted-in surfaces (chrome, FAB, pills,
    // small controls — see [lens]) become AGSL lenses over the recorded
    // backdrop when the Liquid style is active. Cards and every other
    // surface keep the translucent + sheen rendering below, as do Frost
    // and the other glass styles, everything on API < 33, separate
    // windows (sheets/dialogs get no backdrop), and surfaces drawn before
    // the backdrop has been laid out (e.g. the welcome flow).
    val lensBackdrop = LocalLensBackdrop.current
    if (lens && p.isLiquidGlass && lensBackdrop != null && lensBackdrop.size != IntSize.Zero && LensSupported) {
        val baseStyle = when {
            elevated -> LensStyle.Bar
            blurRadius <= 10.dp -> LensStyle.Chip
            else -> LensStyle.Card
        }
        // A caller-supplied tint (e.g. the primary CTA) survives as the
        // lens's body colour at reduced strength.
        val style = tint?.let { baseStyle.copy(bodyTint = it.copy(alpha = it.alpha * 0.45f)) } ?: baseStyle
        return@composed this
            .then(if (elevated) Modifier.shadow(8.dp, shape, clip = false) else Modifier)
            .liquidLens(
                backdrop = lensBackdrop,
                shape = shape,
                style = style,
                fallbackSurface = surface,
                fallback = { clip(shape).background(surface) }
            )
            .clip(shape)
    }

    this
        .then(
            if (elevated && p.isGlass) Modifier.shadow(8.dp, shape, clip = false) else Modifier
        )
        .clip(shape)
        .background(surface)
        .then(
            if (p.isGlass && withHighlight) {
                Modifier.drawWithCache {
                    // Liquid surfaces get a stronger specular sheen than
                    // plain glass — that highlight is what reads as the
                    // liquid "refraction" over the drifting gradient.
                    val sheenTop = when {
                        p.isLiquidGlass && p.isLight -> 0.52f
                        p.isLiquidGlass -> 0.22f
                        p.isLight -> 0.34f
                        else -> 0.14f
                    }
                    val sheenMid = when {
                        p.isLiquidGlass && p.isLight -> 0.10f
                        p.isLiquidGlass -> 0.04f
                        p.isLight -> 0.06f
                        else -> 0.02f
                    }
                    val sheen = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = sheenTop),
                        0.45f to Color.White.copy(alpha = sheenMid),
                        1f to Color.Transparent
                    )
                    onDrawBehind {
                        drawRect(sheen)
                    }
                }
            } else {
                Modifier
            }
        )
        .then(
            if (withBorder) {
                Modifier.themedBorder(p, shape, width = if (p.isGlass) 0.85.dp else 1.dp)
            } else {
                Modifier
            }
        )
}

/**
 * The shared themed surface token for cards, chips, icon buttons, rows and
 * tiles: Neo-Brutalism thick border + hard shadow, Cyber chamfered neon
 * panel, Metro flat square, Glass/Liquid/Frost translucent specular,
 * Classic/AMOLED/Material You/Custom palette card with themed border.
 * Plain `.background(p.chip, shape)` bypasses all of that — route surfaces
 * through here (or [liquidGlass], which this wraps) instead.
 */
fun Modifier.themedSurface(
    shape: Shape,
    fill: Color? = null,
    elevated: Boolean = false,
    withBorder: Boolean = true
): Modifier = liquidGlass(shape = shape, tint = fill, elevated = elevated, withBorder = withBorder)

/**
 * Hero/banner surface: a primary-to-accent gradient only where the style
 * allows gradients (Classic, Glass/Liquid/Frost, AMOLED, Material You,
 * Custom). Neo-Brutalism, Metro and Cyber are flat styles — they get a
 * solid primary slab with their own border/shadow/chamfer instead of a
 * rounded gradient card floating in a flat screen.
 */
fun Modifier.themedHeroSurface(shape: Shape): Modifier = composed {
    val p = LocalPalette.current
    if (p.isNeoBrutalist || p.isMetro || p.isCyber) {
        liquidGlass(shape = shape, tint = p.primaryGradientFill)
    } else {
        this.clip(shape)
            .background(Brush.linearGradient(listOf(p.primaryGradientFill, p.accentGradientFill)))
            .themedBorder(p, shape)
    }
}

/** Dropdown menu shape per theme family (Neo 8dp, Metro square via shim, Cyber chamfer via shim). */
fun themedMenuShape(p: SeriePalette): Shape =
    if (p.isNeoBrutalist) RoundedCornerShape(8.dp) else RoundedCornerShape(20.dp)

/** Menu edge: Neo thick border, Cyber neon edge, Glass specular-ish, else none. */
fun themedMenuBorder(p: SeriePalette): BorderStroke? = when {
    p.isNeoBrutalist -> BorderStroke(2.5.dp, p.border)
    p.isCyber -> BorderStroke(1.5.dp, p.accentForeground)
    p.isGlass -> BorderStroke(0.75.dp, Color.White.copy(alpha = if (p.isLight) 0.65f else 0.30f))
    else -> null
}

/** Flat styles cast no soft shadow. */
fun themedMenuShadow(p: SeriePalette) =
    if (p.isNeoBrutalist || p.isMetro) 0.dp else 8.dp

/** Translucent floating chrome (nav bar, top bar) or Neo-Brutalist solid chrome. */
fun Modifier.glassChrome(
    p: SeriePalette,
    shape: Shape
): Modifier = composed {
    // Metro chrome is a flat solid bar: no border, no shadow, no glass.
    if (p.isMetro) return@composed this.background(p.surface)
    // Cyber chrome is a solid console bar with a bright edge and a stronger halo.
    if (p.isCyber) return@composed this.cyberPanel(p, shape, p.surface, elevated = true)
    if (p.isNeoBrutalist) {
        return@composed this.neoBrutalist(
            backgroundColor = p.surface,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp
        )
    }
    val surfaceTint = if (p.isGlass) {
        if (p.isLight) Color.White.copy(alpha = 0.68f)
        else Color(0xFF0B1324).copy(alpha = 0.72f)
    } else {
        p.surface
    }
    liquidGlass(
        shape = shape,
        tint = surfaceTint,
        blurRadius = 12.dp,
        refractionHeight = 18.dp,
        refractionAmount = 36.dp,
        chromaticAberration = true,
        elevated = true,
        withHighlight = true,
        withBorder = true,
        lens = true
    )
}

/**
 * Provides an ambient glass background inside standalone Android windows
 * such as [androidx.compose.material3.ModalBottomSheet] and [androidx.compose.ui.window.Dialog],
 * or a crisp solid surface for Neo-Brutalism.
 */
@Composable
fun LiquidSheetHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(p.surface)
        ) {
            content()
        }
        return
    }
    if (p.isCyber) {
        // Sheets and dialogs live in their own window, so they carry their own
        // little backdrop: a solid console panel with a neon rail along the top.
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(p.surface)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(p.accent.copy(alpha = 0.12f), Color.Transparent),
                            endY = size.height.coerceAtMost(180.dp.toPx())
                        )
                    )
                    drawLine(
                        color = p.accentForeground,
                        start = Offset.Zero,
                        end = Offset(size.width, 0f),
                        strokeWidth = 2.dp.toPx()
                    )
                }
        ) {
            content()
        }
        return
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(if (p.isGlass) p.surface.copy(alpha = if (p.isLight) 0.92f else 0.88f) else p.surface)
                if (p.isGlass) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                p.primary.copy(alpha = if (p.isLight) 0.16f else 0.22f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.15f, size.height * 0.12f),
                            radius = size.maxDimension * 0.65f
                        ),
                        center = Offset(size.width * 0.15f, size.height * 0.12f),
                        radius = size.maxDimension * 0.65f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                p.accent.copy(alpha = if (p.isLight) 0.14f else 0.18f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.88f, size.height * 0.72f),
                            radius = size.maxDimension * 0.6f
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.72f),
                        radius = size.maxDimension * 0.6f
                    )
                }
            }
    ) {
        content()
    }
}

/**
 * Full-screen backdrop.
 *
 * The cached base gradient + luminous orbs + the Custom background image
 * live on [modifier] (the captured [LayerBackdrop]) so glass cards never
 * re-blur every idle frame — and so the AGSL lens refracts the user's
 * photo, not just the gradient under it. When
 * [SeriePalette.animatedGradient] is active, a lightweight GPU-translated glow
 * layer drifts smoothly above the recorded layer without invalidating
 * the backdrop cache (the glow is deliberately not sampled by the lens).
 */
@Composable
fun SerieeBackground(p: SeriePalette, modifier: Modifier = Modifier) {
    if (p.isCyber) {
        CyberBackdrop(p, modifier)
        return
    }
    val gradient = p.gradient
    Box(modifier = Modifier.fillMaxSize()) {
        // Recorded lens source: gradient/orbs plus the Custom background
        // image, so lens surfaces refract the photo the user actually
        // sees instead of looking like opaque gradient patches over it.
        // Own layer (like CyberBackdrop): the static gradient/orbs/photo
        // raster is cached instead of being replayed into every scroll
        // frame above it. The lens still records this content — photo
        // included — whenever the palette or image actually changes.
        Box(modifier = modifier.fillMaxSize().graphicsLayer()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.bg)
                    .then(
                        if (gradient != null && !p.isNeoBrutalist) {
                            Modifier.drawWithCache {
                                val linear = Brush.linearGradient(colors = gradient)
                                val orbA = if (p.isGlass) {
                                    Brush.radialGradient(
                                        colors = listOf(
                                            // Liquid light gets stronger glows: the
                                            // lens needs colour behind it or every
                                            // surface reads as flat grey.
                                            p.primary.copy(
                                                alpha = when {
                                                    p.isLiquidGlass && p.isLight -> 0.40f
                                                    p.isLight -> 0.28f
                                                    else -> 0.32f
                                                }
                                            ),
                                            Color.Transparent
                                        ),
                                        center = Offset(size.width * 0.22f, size.height * 0.16f),
                                        radius = size.width * 0.65f
                                    )
                                } else null
                                val orbB = if (p.isGlass) {
                                    Brush.radialGradient(
                                        colors = listOf(
                                            p.accent.copy(
                                                alpha = when {
                                                    p.isLiquidGlass && p.isLight -> 0.32f
                                                    p.isLight -> 0.22f
                                                    else -> 0.24f
                                                }
                                            ),
                                            Color.Transparent
                                        ),
                                        center = Offset(size.width * 0.82f, size.height * 0.50f),
                                        radius = size.width * 0.60f
                                    )
                                } else null
                                val orbC = if (p.isGlass) {
                                    Brush.radialGradient(
                                        colors = listOf(
                                            (gradient.lastOrNull() ?: p.accent).copy(
                                                alpha = when {
                                                    p.isLiquidGlass && p.isLight -> 0.36f
                                                    p.isLight -> 0.26f
                                                    else -> 0.30f
                                                }
                                            ),
                                            Color.Transparent
                                        ),
                                        center = Offset(size.width * 0.38f, size.height * 0.86f),
                                        radius = size.width * 0.70f
                                    )
                                } else null
                                onDrawBehind {
                                    drawRect(linear)
                                    orbA?.let {
                                        drawCircle(
                                            brush = it,
                                            center = Offset(size.width * 0.22f, size.height * 0.16f),
                                            radius = size.width * 0.65f
                                        )
                                    }
                                    orbB?.let {
                                        drawCircle(
                                            brush = it,
                                            center = Offset(size.width * 0.82f, size.height * 0.50f),
                                            radius = size.width * 0.60f
                                        )
                                    }
                                    orbC?.let {
                                        drawCircle(
                                            brush = it,
                                            center = Offset(size.width * 0.38f, size.height * 0.86f),
                                            radius = size.width * 0.70f
                                        )
                                    }
                                }
                            }
                        } else Modifier
                    )
            )

            ThemeBackdropImage()
        }

        if (gradient != null && !p.isNeoBrutalist && p.animatedGradient && p.isGlass && !LocalReduceMotion.current) {
            // The glow drifts once when the palette appears, then settles:
            // an endless transition keeps the frame clock (and the GPU)
            // busy for as long as the app is open, for a slow +/-8% shift of
            // a soft glow. The layer lives outside the recorded backdrop
            // either way, so glass surfaces are unaffected.
            // Keyed on the structural flags, not the whole palette: during
            // a theme cross-fade the palette is a new value every frame,
            // and keying on it restarted the 14 s drift on every one of
            // those frames. The drift value itself is read inside the
            // graphicsLayer block below (draw phase), so animating it
            // never recomposes this subtree.
            val driftAnim = remember(p.isLight, p.isGlass, p.isLiquidGlass) { Animatable(-1f) }
            LaunchedEffect(p.isLight, p.isGlass, p.isLiquidGlass) {
                driftAnim.animateTo(1f, tween(durationMillis = 14_000, easing = LinearEasing))
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val drift = driftAnim.value
                        translationX = size.width * 0.08f * drift
                        translationY = size.height * 0.04f * drift
                    }
                    .drawWithCache {
                        val glowA = Brush.radialGradient(
                            colors = listOf(
                                p.primary.copy(alpha = if (p.isLight) 0.14f else 0.16f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.30f, size.height * 0.22f),
                            radius = size.width * 0.55f
                        )
                        val glowB = Brush.radialGradient(
                            colors = listOf(
                                (gradient.lastOrNull() ?: p.accent).copy(
                                    alpha = if (p.isLight) 0.12f else 0.15f
                                ),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.72f, size.height * 0.76f),
                            radius = size.width * 0.58f
                        )
                        onDrawBehind {
                            drawCircle(
                                brush = glowA,
                                center = Offset(size.width * 0.30f, size.height * 0.22f),
                                radius = size.width * 0.55f
                            )
                            drawCircle(
                                brush = glowB,
                                center = Offset(size.width * 0.72f, size.height * 0.76f),
                                radius = size.width * 0.58f
                            )
                        }
                    }
            )
        }
    }
}

@Composable
fun SerieeSurface(
    modifier: Modifier = Modifier,
    shape: Shape = SerieeShape.card,
    level: Int = 1,
    content: @Composable () -> Unit
) {
    val p = LocalPalette.current
    val bg = when (level) {
        0 -> p.bg
        2 -> p.elevated
        else -> p.card
    }
    Box(
        modifier = when {
            p.isNeoBrutalist && level > 0 -> modifier.neoBrutalist(
                backgroundColor = bg,
                borderColor = p.border,
                shadowColor = p.border,
                borderWidth = 2.5.dp,
                shadowOffset = 4.dp,
                cornerRadius = 8.dp
            )
            level > 0 && p.isCyber -> modifier.cyberPanel(
                p = p,
                shape = shape,
                fill = bg,
                elevated = level >= 2
            )
            level > 0 && p.isGlass -> modifier.liquidGlass(
                shape = shape,
                tint = bg,
                blurRadius = 12.dp,
                refractionHeight = 10.dp,
                refractionAmount = 16.dp,
                chromaticAberration = false
            )
            else -> modifier
                .clip(shape)
                .background(bg)
                .then(if (level > 0) Modifier.themedBorder(p, shape) else Modifier)
        }
    ) {
        content()
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val p = LocalPalette.current
    if (p.isCyber) {
        // Terminal comment header: `// TITLE` with a `> subtitle` prompt line.
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "//",
                        modifier = Modifier.clearAndSetSemantics {},
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accentForeground
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        title.uppercase(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        color = p.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (subtitle != null) {
                    Text(
                        "> $subtitle",
                        fontSize = 11.sp,
                        color = p.muted,
                        modifier = Modifier.clearAndSetSemantics {
                            contentDescription = subtitle
                        }
                    )
                }
            }
            trailing?.invoke()
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (p.isMetro) title.lowercase() else title,
                fontSize = if (p.isMetro) 22.sp else 15.sp,
                fontWeight = when {
                    p.isMetro -> FontWeight.Light
                    p.isNeoBrutalist -> FontWeight.ExtraBold
                    else -> FontWeight.Bold
                },
                color = p.text
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = p.muted
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * Visible keyboard/D-pad focus ring for custom controls whose indication is
 * null (#386). Touch users never see it; focus navigation gets a 2dp ring in
 * the given colour/shape.
 */
/** Scale factor capping a label's effective size past font scale 1.3 (#386). */
internal fun cappedLabelScale(fontScale: Float): Float =
    // Raised 1.3 -> 1.6 (a11y M10): large-text users keep more of
    // their setting; labels ellipsize rather than hard-clip.
    if (fontScale > 1.6f) 1.6f / fontScale else 1f

fun Modifier.focusRing(color: Color, shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, color, shape) else Modifier)
}

@Composable
fun IconPillButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    tint: Color? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = LocalPalette.current
    val disabledAlpha = if (enabled) 1f else 0.45f
    // 48dp hit area around the unchanged visual face (#186), following the
    // GoalStepButton precedent: the face keeps its size, taps land on the
    // surrounding box.
    if (p.isNeoBrutalist) {
      Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer { alpha = disabledAlpha }
            .focusRing(p.accentForeground, CircleShape)
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
            .semantics { contentDescription?.let { this.contentDescription = it } },
        contentAlignment = Alignment.Center
      ) {
        NeoBrutalistBox(
            modifier = Modifier.size(44.dp),
            backgroundColor = NeoBrutalistColors.OffWhite,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
            cornerRadius = 8.dp,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                // OffWhite is a light surface even in dark Neo-Brutalism, so the
                // palette's light text colour would be almost invisible here.
                tint = tint ?: NeoBrutalistColors.Black,
                modifier = Modifier.size(18.dp)
            )
        }
      }
        return
    }
    if (p.isMetro) {
        // Windows Phone app-bar button: a thin ring that fills while pressed.
        val metroInteraction = remember { MutableInteractionSource() }
        val metroPressed by metroInteraction.collectIsPressedAsState()
        val ring = tint ?: p.text
        Box(
            modifier = modifier
                .size(48.dp)
                .graphicsLayer { alpha = disabledAlpha }
                .focusRing(p.accentForeground, TrueCircleShape)
                .clickable(
                    interactionSource = metroInteraction,
                    indication = null,
                    role = Role.Button,
                    enabled = enabled,
                    onClick = onClick
                )
                .semantics { contentDescription?.let { this.contentDescription = it } },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .metroTilt(metroInteraction)
                    .clip(TrueCircleShape)
                    .background(if (metroPressed) ring else Color.Transparent)
                    .border(2.dp, ring, TrueCircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (metroPressed) p.bg else ring,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = motionSpec(SerieeMotion.SnappySpring),
        label = "iconPillScale"
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer { alpha = disabledAlpha }
            .focusRing(p.accentForeground, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = onClick
            )
            .semantics { contentDescription?.let { this.contentDescription = it } },
        contentAlignment = Alignment.Center
    ) {
      Box(
        modifier = Modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .liquidGlass(
                shape = CircleShape,
                tint = if (p.isGlass) {
                    if (p.isLight) Color.White.copy(alpha = 0.52f)
                    else Color.White.copy(alpha = 0.14f)
                } else p.chip,
                blurRadius = 12.dp,
                refractionHeight = 8.dp,
                refractionAmount = 14.dp,
                chromaticAberration = false,
                lens = true
            ),
        contentAlignment = Alignment.Center
      ) {
        Icon(icon, contentDescription = null, tint = tint ?: p.text.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
      }
    }
}

@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    showChevron: Boolean = true,
    tint: Color? = null,
    enabled: Boolean = true,
    // Background action in flight (issue #536): spinner replaces the
    // icon, the row locks, and TalkBack announces title + status as one
    // polite live region instead of meeting a silent disabled row.
    loading: Boolean = false,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRing(p.accentForeground, RoundedCornerShape(12.dp))
            .then(
                if (loading) {
                    Modifier.semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                    }
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.Button, enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            SerieeCircularProgress(
                modifier = Modifier.size(20.dp).clearAndSetSemantics {},
                color = p.accentForeground,
                strokeWidth = 2.dp
            )
        } else {
            Icon(icon, contentDescription = null, tint = tint ?: p.text, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            fontSize = 14.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
            color = if (enabled) p.text else p.muted,
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            Text(
                value,
                fontSize = 11.sp,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(4.dp))
        }
        if (showChevron && !loading) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = if (p.isNeoBrutalist) p.text else p.muted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun RadioCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = modifier.fillMaxWidth(),
            onClick = onClick,
            role = Role.RadioButton,
            selected = selected,
            backgroundColor = if (selected) NeoBrutalistColors.Yellow else p.surface,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 3.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (selected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = NeoBrutalistColors.Black,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (selected) NeoBrutalistColors.Black else p.text
                    )
                    Text(
                        subtitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (selected) NeoBrutalistColors.Black.copy(alpha = 0.8f) else p.muted,
                        lineHeight = 15.sp
                    )
                }
            }
        }
        return
    }
    val tintColor by animateColorAsState(
        targetValue = if (selected) {
            p.primary.copy(alpha = if (p.isGlass) 0.22f else 0.12f)
        } else if (p.isGlass) {
            if (p.isLight) Color.White.copy(alpha = 0.44f) else Color.White.copy(alpha = 0.08f)
        } else {
            p.chip
        },
        animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
        label = "radioTint"
    )
    val cardShape = SerieeShape.field
    Row(
        modifier = modifier
            .fillMaxWidth()
            .themedSurface(cardShape, tintColor)
            .border(
                width = if (selected) 1.dp else if (p.isGlass) 0.75.dp else 1.dp,
                color = if (selected) p.primaryForeground else p.border,
                shape = cardShape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (selected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) p.primaryForeground else p.muted,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            Text(subtitle, fontSize = 11.sp, color = p.muted, lineHeight = 15.sp)
        }
    }
}

@Composable
fun SegmentedTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    if (labels.isEmpty()) return
    val animatedIndex by animateFloatAsState(
        targetValue = selected.coerceIn(0, labels.lastIndex).toFloat(),
        animationSpec = motionSpec(SerieeMotion.SleekSpring),
        label = "segmentedTabIndex"
    )
    // Cap the effective label size past font scale 1.3 so long labels
    // ellipsize instead of hard-clipping at font 2.0 (#386).
    val fontScale = LocalDensity.current.fontScale
    val labelScale = cappedLabelScale(fontScale)

    if (p.isNeoBrutalist) {
        val neoContainerModifier = modifier
            .fillMaxWidth()
            .neoBrutalist(
                backgroundColor = p.chip,
                borderColor = p.border,
                shadowColor = p.border,
                borderWidth = 2.5.dp,
                shadowOffset = 3.dp,
                cornerRadius = 8.dp
            )
            .padding(4.dp)
        // The sliding pill needs the container width, which is only known after
        // measurement. Drawing it in the draw phase keeps this component free of
        // BoxWithConstraints (a SubcomposeLayout), so it also works inside
        // popups/dropdowns that measure their content with intrinsics.
        Box(modifier = neoContainerModifier) {
            val pillShape = RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        // selected may be -1 when the active tab lives in
                        // another row (import sheet source picker).
                        if (selected !in labels.indices) return@drawBehind
                        val tabWidth = size.width / labels.size
                        val left = tabWidth * animatedIndex
                        val corner = CornerRadius(6.dp.toPx())
                        // Face stays 34dp tall inside the 48dp hit row (#186).
                        val faceHeight = 34.dp.toPx().coerceAtMost(size.height)
                        val faceTop = (size.height - faceHeight) / 2f
                        drawRoundRect(
                            color = NeoBrutalistColors.Yellow,
                            topLeft = Offset(left, faceTop),
                            size = Size(tabWidth, faceHeight),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = NeoBrutalistColors.Black,
                            topLeft = Offset(left, faceTop),
                            size = Size(tabWidth, faceHeight),
                            cornerRadius = corner,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
            )
            Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
                labels.forEachIndexed { index, label ->
                    val active = index == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(pillShape)
                            .focusRing(NeoBrutalistColors.Black, pillShape)
                            .selectable(selected = active, role = Role.Tab) { onSelect(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            fontFamily = FontFamily.Monospace,
                            fontSize = (11f * labelScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (active) NeoBrutalistColors.Black else p.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
        return
    }

    val containerTint = if (p.isGlass) {
        if (p.isLight) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.10f)
    } else p.chip

    Box(
        modifier = modifier
            .fillMaxWidth()
            .themedSurface(SerieeShape.pill, containerTint)
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    if (selected !in labels.indices) return@drawBehind
                    val tabWidth = size.width / labels.size
                    val left = tabWidth * animatedIndex
                    // Face stays 36dp tall inside the 48dp hit row (#186).
                    val faceHeight = 36.dp.toPx().coerceAtMost(size.height)
                    val faceTop = (size.height - faceHeight) / 2f
                    val corner = if (p.isMetro || p.isCyber) CornerRadius.Zero else CornerRadius(faceHeight / 2f)
                    drawRoundRect(
                        // Flat styles get a solid indicator; gradients are
                        // for Classic/Glass-family palettes only.
                        brush = if (p.isMetro || p.isCyber) {
                            SolidColor(p.primaryGradientFill)
                        } else {
                            Brush.horizontalGradient(
                                listOf(p.primaryGradientFill, p.accentGradientFill)
                            )
                        },
                        topLeft = Offset(left, faceTop),
                        size = Size(tabWidth, faceHeight),
                        cornerRadius = corner
                    )
                    if (p.isGlass) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.45f),
                            topLeft = Offset(left, faceTop),
                            size = Size(tabWidth, faceHeight),
                            cornerRadius = corner,
                            style = Stroke(width = 0.75.dp.toPx())
                        )
                    }
                }
        )
        Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                val textColor by animateColorAsState(
                    targetValue = if (active) p.onPrimaryAccent else p.muted,
                    animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
                    label = "segText_$index"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(SerieeShape.pill)
                        .focusRing(p.accentForeground, SerieeShape.pill)
                        .selectable(
                            selected = active,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = (12f * labelScale).sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

/** True when the user turned on Reduce motion (Look & Feel settings). */
val LocalReduceMotion = compositionLocalOf { false }

/** Data saver (#18): low-res posters + deferred Discover image fetches. */
val LocalDataSaver = compositionLocalOf { false }

/**
 * False while the content is not actually visible — a non-active pager
 * page, a dialog covering the shell, or the app backgrounded. Perpetual
 * (infinite) animations and minute tickers check this and rest in their
 * static pose instead of redrawing unseen content every frame. Defaults
 * to true so dialogs, the lock gate and previews animate normally; the
 * shell narrows it for the pager/chrome subtree. This is visibility
 * gating only — it never changes what is drawn, just whether it moves.
 */
val LocalAnimationsActive = compositionLocalOf { true }

/**
 * Icon-only sibling of [SegmentedTabs]: the same sliding pill, but each
 * tab shows an icon instead of a text label. Used for the appearance
 * mode (system / light / dark), whose symbols are self-explanatory; the
 * [contentDescriptions] keep every tab nameable for TalkBack.
 */
@Composable
fun SegmentedIconTabs(
    icons: List<ImageVector>,
    contentDescriptions: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    if (icons.isEmpty()) return
    val animatedIndex by animateFloatAsState(
        targetValue = selected.coerceIn(0, icons.lastIndex).toFloat(),
        animationSpec = motionSpec(SerieeMotion.SleekSpring),
        label = "segmentedIconTabIndex"
    )

    if (p.isNeoBrutalist) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .neoBrutalist(
                    backgroundColor = p.chip,
                    borderColor = p.border,
                    shadowColor = p.border,
                    borderWidth = 2.5.dp,
                    shadowOffset = 3.dp,
                    cornerRadius = 8.dp
                )
                .padding(4.dp)
        ) {
            val pillShape = RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        val tabWidth = size.width / icons.size
                        val left = tabWidth * animatedIndex
                        val corner = CornerRadius(6.dp.toPx())
                        // Face stays 34dp tall inside the 48dp hit row (#186).
                        val faceHeight = 34.dp.toPx().coerceAtMost(size.height)
                        val faceTop = (size.height - faceHeight) / 2f
                        drawRoundRect(
                            color = NeoBrutalistColors.Yellow,
                            topLeft = Offset(left, faceTop),
                            size = Size(tabWidth, faceHeight),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = NeoBrutalistColors.Black,
                            topLeft = Offset(left, faceTop),
                            size = Size(tabWidth, faceHeight),
                            cornerRadius = corner,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                icons.forEachIndexed { index, icon ->
                    val active = index == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(pillShape)
                            .selectable(selected = active, role = Role.Tab) { onSelect(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            icon,
                            contentDescription = contentDescriptions.getOrNull(index),
                            tint = NeoBrutalistColors.Black,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        return
    }

    val containerTint = if (p.isGlass) {
        if (p.isLight) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.10f)
    } else p.chip

    Box(
        modifier = modifier
            .fillMaxWidth()
            .themedSurface(SerieeShape.pill, containerTint)
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val tabWidth = size.width / icons.size
                    val left = tabWidth * animatedIndex
                    // Face stays 36dp tall inside the 48dp hit row (#186).
                    val faceHeight = 36.dp.toPx().coerceAtMost(size.height)
                    val faceTop = (size.height - faceHeight) / 2f
                    val corner = if (p.isMetro || p.isCyber) CornerRadius.Zero else CornerRadius(faceHeight / 2f)
                    drawRoundRect(
                        // Flat styles get a solid indicator; gradients are
                        // for Classic/Glass-family palettes only.
                        brush = if (p.isMetro || p.isCyber) {
                            SolidColor(p.primaryGradientFill)
                        } else {
                            Brush.horizontalGradient(
                                listOf(p.primaryGradientFill, p.accentGradientFill)
                            )
                        },
                        topLeft = Offset(left, faceTop),
                        size = Size(tabWidth, faceHeight),
                        cornerRadius = corner
                    )
                    if (p.isGlass) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.45f),
                            topLeft = Offset(left, faceTop),
                            size = Size(tabWidth, faceHeight),
                            cornerRadius = corner,
                            style = Stroke(width = 0.75.dp.toPx())
                        )
                    }
                }
        )
        Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            icons.forEachIndexed { index, icon ->
                val active = index == selected
                val iconTint by animateColorAsState(
                    targetValue = if (active) p.onPrimaryAccent else p.muted,
                    animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
                    label = "segIcon_$index"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(SerieeShape.pill)
                        .focusRing(p.accentForeground, SerieeShape.pill)
                        .selectable(
                            selected = active,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = contentDescriptions.getOrNull(index),
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    gradient: Boolean = false
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            onClick = onClick,
            enabled = enabled,
            role = Role.Button,
            backgroundColor = if (enabled) NeoBrutalistColors.Yellow else p.chip,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled) NeoBrutalistColors.Black else p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = motionSpec(SerieeMotion.SnappySpring),
        label = "primaryBtnScale"
    )
    val tintColor = if (enabled) {
        p.primary.copy(alpha = if (p.isGlass) 0.78f else 1f)
    } else {
        p.chip
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (p.isMetro) Modifier.metroTilt(interaction) else Modifier)
            .liquidGlass(
                shape = SerieeShape.pill,
                tint = tintColor,
                blurRadius = 12.dp,
                refractionHeight = 10.dp,
                refractionAmount = 16.dp,
                chromaticAberration = false,
                elevated = enabled && p.isGlass,
                withBorder = true,
                lens = true
            )
            .then(
                // Gradient overlay only where the style allows gradients;
                // painting it over liquidGlass hid the Cyber neon edge and
                // made Metro (flat) gradient. Neo returned earlier.
                if (enabled && gradient && !p.isMetro && !p.isCyber) {
                    Modifier.background(
                        Brush.horizontalGradient(
                            listOf(
                                p.primaryGradientFill.copy(alpha = if (p.isGlass) 0.68f else 1f),
                                p.accentGradientFill.copy(alpha = if (p.isGlass) 0.68f else 1f)
                            )
                        )
                    )
                } else Modifier
            )
            .focusRing(p.accentForeground, SerieeShape.pill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (p.isCyber) text.uppercase() else text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = if (p.isCyber) 1.2.sp else TextUnit.Unspecified,
            color = if (enabled) (if (gradient && !p.isMetro && !p.isCyber) p.onPrimaryAccent else p.onPrimary) else p.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            onClick = onClick,
            enabled = enabled,
            role = Role.Button,
            backgroundColor = p.surface,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) p.text else p.muted
            )
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = motionSpec(SerieeMotion.SnappySpring),
        label = "secondaryBtnScale"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (p.isMetro) Modifier.metroTilt(interaction) else Modifier)
            .liquidGlass(
                shape = SerieeShape.pill,
                tint = if (p.isGlass) {
                    if (p.isLight) Color.White.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.12f)
                } else p.chip,
                blurRadius = 12.dp,
                refractionHeight = 10.dp,
                refractionAmount = 16.dp,
                chromaticAberration = false,
                lens = true
            )
            .focusRing(p.accentForeground, SerieeShape.pill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (p.isCyber) text.uppercase() else text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = if (p.isCyber) 1.2.sp else TextUnit.Unspecified,
            color = if (enabled) p.text else p.muted
        )
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    hint: String,
    ctaLabel: String? = null,
    onCta: (() -> Unit)? = null,
    secondaryCtaLabel: String? = null,
    onSecondaryCta: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    mascot: Boolean = false,
    notFound: Boolean = false
) {
    val p = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (p.isNeoBrutalist) {
            if (notFound) {
                NotFoundCat(Modifier.size(170.dp))
            } else if (mascot) {
                SerieeMascot()
            } else {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .neoBrutalist(
                            backgroundColor = NeoBrutalistColors.SkyBlue,
                            borderColor = p.border,
                            shadowColor = p.border,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(28.dp))
                }
            }
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = p.text, textAlign = TextAlign.Center)
            Text(hint, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.muted, textAlign = TextAlign.Center, lineHeight = 17.sp)
            if (ctaLabel != null && onCta != null) {
                Spacer(Modifier.height(4.dp))
                NeoBrutalistBox(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = onCta,
                    role = Role.Button,
                    backgroundColor = NeoBrutalistColors.Yellow,
                    borderColor = p.border,
                    shadowColor = p.border,
                    borderWidth = 2.5.dp,
                    shadowOffset = 4.dp,
                    cornerRadius = 8.dp,
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        ctaLabel,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeoBrutalistColors.Black
                    )
                }
            }
            if (secondaryCtaLabel != null && onSecondaryCta != null) {
                NeoBrutalistBox(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = onSecondaryCta,
                    role = Role.Button,
                    backgroundColor = NeoBrutalistColors.PureWhite,
                    borderColor = p.border,
                    shadowColor = p.border,
                    borderWidth = 2.5.dp,
                    shadowOffset = 4.dp,
                    cornerRadius = 8.dp,
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        secondaryCtaLabel,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeoBrutalistColors.Black
                    )
                }
            }
            return
        }
        if (notFound) {
            NotFoundCat(Modifier.size(170.dp))
        } else if (mascot) {
            SerieeMascot()
        } else {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .liquidGlass(
                        shape = CircleShape,
                        tint = if (p.isGlass) {
                            if (p.isLight) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f)
                        } else p.chip,
                        blurRadius = 16.dp,
                        refractionHeight = 14.dp,
                        refractionAmount = 24.dp,
                        elevated = true,
                        lens = true
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = p.accentForeground, modifier = Modifier.size(28.dp))
            }
        }
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text, textAlign = TextAlign.Center)
        Text(hint, fontSize = 12.sp, color = p.muted, textAlign = TextAlign.Center, lineHeight = 17.sp)
        if (ctaLabel != null && onCta != null) {
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .liquidGlass(
                        shape = SerieeShape.pill,
                        tint = p.primary.copy(alpha = if (p.isGlass) 0.80f else 1f),
                        blurRadius = 14.dp,
                        refractionHeight = 10.dp,
                        refractionAmount = 18.dp,
                        elevated = p.isGlass,
                        lens = true
                    )
                    .clickable(role = Role.Button, onClick = onCta)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(ctaLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.onPrimary)
            }
        }
        if (secondaryCtaLabel != null && onSecondaryCta != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .themedSurface(SerieeShape.pill, p.chip)
                    .clickable(role = Role.Button, onClick = onSecondaryCta)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(secondaryCtaLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
        }
    }
}

/** Shared drag handle for every [androidx.compose.material3.ModalBottomSheet]. */
@Composable
fun SheetDragHandle() {
    val p = LocalPalette.current
    Box(
        Modifier
            .padding(top = 12.dp, bottom = 6.dp)
            .size(
                width = when {
                    p.isNeoBrutalist -> 48.dp
                    p.isCyber -> 36.dp
                    else -> 40.dp
                },
                height = when {
                    p.isNeoBrutalist -> 6.dp
                    p.isCyber -> 3.dp
                    else -> 5.dp
                }
            )
            .clip(if (p.isCyber) RectangleShape else RoundedCornerShape(if (p.isNeoBrutalist) 2.dp else 50.dp))
            .background(
                when {
                    p.isCyber -> p.accent
                    p.isNeoBrutalist -> p.border
                    // Metro's border token is transparent: the handle
                    // vanished. Accent tile colour reads on the sheet.
                    p.isMetro -> p.accent
                    p.isGlass -> Color.White.copy(alpha = if (p.isLight) 0.7f else 0.35f)
                    else -> p.muted
                }
            )
    )
}

/**
 * [Brush.horizontalGradient] needs at least two stops when no explicit
 * colorStops are given. Callers legitimately pass a single brand colour for a
 * solid bar (e.g. the weekly-goal bar), so expand one colour into two
 * identical stops; an empty list falls back to the theme pair.
 */
internal fun progressGradientColors(colors: List<Color>?, primary: Color, accent: Color): List<Color> {
    val base = colors?.takeIf { it.isNotEmpty() } ?: listOf(primary, accent)
    return if (base.size == 1) listOf(base[0], base[0]) else base
}

@Composable
fun GradientProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    colors: List<Color>? = null,
    track: Color? = null,
    height: Dp? = null
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistProgressBar(
            fraction = fraction,
            modifier = modifier,
            fillColor = colors?.firstOrNull() ?: p.success,
            trackColor = track ?: p.chip,
            borderColor = p.border,
            shadowColor = p.border,
            height = height ?: 13.dp
        )
        return
    }
    if (p.isCyber) {
        CyberProgressBar(
            fraction = fraction,
            modifier = modifier,
            colors = colors,
            track = track,
            height = height
        )
        return
    }
    val clamped = fraction.coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = motionSpec(SerieeMotion.SmoothSpring),
        label = "progressFill"
    )
    val resolvedTrack = track ?: if (p.isGlass) {
        if (p.isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f)
    } else p.chip
    val fillColors = progressGradientColors(colors, p.primary, p.accent)
    val pillShape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .progressSemantics(clamped)
            .height(height ?: 6.dp)
            .clip(pillShape)
            .background(resolvedTrack)
            .drawBehind {
                if (animatedFraction > 0f) {
                    val fillW = (size.width * animatedFraction).coerceAtLeast(size.height.coerceAtMost(size.width))
                    drawRoundRect(
                        brush = Brush.horizontalGradient(fillColors),
                        size = Size(fillW, size.height),
                        cornerRadius = if (p.isMetro) CornerRadius.Zero
                        else CornerRadius(size.height / 2f, size.height / 2f)
                    )
                }
            }
    )
}

@Composable
fun StatusBadge(status: WatchStatus, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val color = statusColor(status)
    if (p.isNeoBrutalist) {
        val shape = RoundedCornerShape(6.dp)
        Box(
            modifier = modifier
                .clip(shape)
                .background(color)
                .border(2.dp, NeoBrutalistColors.Black, shape)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (status == WatchStatus.Completed) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    stringResource(status.labelRes).uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeoBrutalistColors.Black
                )
            }
        }
        return
    }
    if (p.isMetro) {
        // A solid status tile with white type, like a Metro live-tile label.
        Box(
            modifier = modifier
                .background(color)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (status == WatchStatus.Completed) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = contrastOn(color), modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    stringResource(status.labelRes).uppercase(),
                    style = MetroLabelStyle,
                    fontSize = 10.sp,
                    color = contrastOn(color)
                )
            }
        }
        return
    }
    if (p.isCyber) {
        // A status LED tag: dim fill, neon outline, tracked caps. Sharp 3dp notch.
        val tagShape = RoundedCornerShape(5.dp)
        Box(
            modifier = modifier
                .clip(tagShape)
                .background(color.copy(alpha = 0.14f))
                .border(1.dp, color.copy(alpha = 0.75f), tagShape)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (status == WatchStatus.Completed) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = p.foregroundOnTint(color, 0.14f), modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    stringResource(status.labelRes).uppercase(),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = p.foregroundOnTint(color, 0.14f),
                    maxLines = 1
                )
            }
        }
        return
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = if (p.isGlass) 0.22f else 0.16f))
            .then(
                if (p.isGlass) Modifier.border(0.75.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
                else Modifier
            )
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (status == WatchStatus.Completed) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = p.foregroundOnTint(color, if (p.isGlass) 0.22f else 0.16f), modifier = Modifier.size(10.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text(
                stringResource(status.labelRes),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.foregroundOnTint(color, if (p.isGlass) 0.22f else 0.16f)
            )
        }
    }
}

/**
 * Theme-following switch (hunt9 M15): the stock Material Switch is a
 * pill in every theme, so Metro/Neo/Cyber got a rounded control on
 * square/chamfered surfaces. Track and thumb shapes go through the
 * package shape shims (square Metro, capped Neo, chamfered Cyber,
 * pill elsewhere) and colours come from the palette, with a real
 * disabled dim. [accentColor] overrides the checked track (reminder
 * orange etc.); [onCheckedChange] null renders display-only for rows
 * that own the toggle themselves.
 */
@Composable
internal fun SerieeSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color? = null,
) {
    val p = LocalPalette.current
    val trackColor = when {
        !enabled -> p.chip.copy(alpha = 0.45f)
        checked -> accentColor ?: p.primary
        else -> p.chip
    }
    val thumbColor = when {
        !enabled -> p.muted.copy(alpha = 0.45f)
        checked -> contrastOn(accentColor ?: p.primary)
        else -> p.muted
    }
    val thumbOffset by animateFloatAsState(
        targetValue = if (checked) 20f else 0f,
        animationSpec = motionSpec(SerieeMotion.PressSpring),
        label = "serieeSwitchThumb",
    )
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 48.dp)
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 52.dp, height = 32.dp)
                .themedSurface(RoundedCornerShape(50), trackColor)
                .then(
                    if (!checked || p.isNeoBrutalist) {
                        Modifier.border(
                            if (p.isNeoBrutalist) 2.dp else 1.dp,
                            if (enabled) p.border else p.border.copy(alpha = 0.45f),
                            RoundedCornerShape(50),
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .offset(x = thumbOffset.dp)
                    .size(24.dp)
                    .themedSurface(CircleShape, thumbColor)
            )
        }
    }
}

/**
 * Theme-following range slider (hunt9 M15): palette colours plus a
 * thumb/track drawn in the theme's shape language instead of the
 * stock Material thumb and rounded track in every theme.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SerieeRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
) {
    val p = LocalPalette.current
    val thumbShape = RoundedCornerShape(50)
    // State-based overload is the one with custom thumb/track.
    // Keyed on the external value so Reset/Apply re-seed it.
    val state = remember(valueRange, steps) {
        androidx.compose.material3.RangeSliderState(
            startValue = value.start,
            endValue = value.endInclusive,
            steps = steps,
            trackRange = valueRange,
        )
    }
    // External changes (Reset / Apply / clear) re-seed the state.
    LaunchedEffect(value) {
        if (state.startValue != value.start) state.startValue = value.start
        if (state.endValue != value.endInclusive) {
            state.endValue = value.endInclusive
        }
    }
    val thumb: @Composable (androidx.compose.material3.RangeSliderState) -> Unit = {
        Box(
            Modifier
                .size(22.dp)
                .themedSurface(thumbShape, p.accent)
                .border(
                    if (p.isNeoBrutalist) 2.dp else 1.dp,
                    if (p.isNeoBrutalist) p.border else contrastOn(p.accent),
                    thumbShape,
                )
        )
    }
    androidx.compose.material3.RangeSlider(
        state = state,
        onValueChange = { range ->
            state.startValue = range.start
            state.endValue = range.endInclusive
            onValueChange(range.start..range.endInclusive)
        },
        modifier = modifier,
        colors = androidx.compose.material3.SliderDefaults.colors(
            thumbColor = p.accent,
            activeTrackColor = p.accent,
            inactiveTrackColor = p.chip,
        ),
        startThumb = thumb,
        endThumb = thumb,
        track = { sliderState ->
            val span = (sliderState.trackRange.endInclusive -
                sliderState.trackRange.start).coerceAtLeast(0.0001f)
            val startFraction = ((sliderState.startValue -
                sliderState.trackRange.start) / span).coerceIn(0f, 1f)
            val endFraction = ((sliderState.endValue -
                sliderState.trackRange.start) / span).coerceIn(0f, 1f)
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(if (p.isNeoBrutalist) 8.dp else 5.dp)
            ) {
                val trackShape = RoundedCornerShape(50)
                Box(
                    Modifier
                        .fillMaxSize()
                        .themedSurface(trackShape, p.chip)
                )
                Box(
                    Modifier
                        .offset(x = maxWidth * startFraction)
                        .width(
                            (maxWidth * (endFraction - startFraction))
                                .coerceAtLeast(0.dp)
                        )
                        .height(if (p.isNeoBrutalist) 8.dp else 5.dp)
                        .themedSurface(trackShape, p.accent)
                )
            }
        },
    )
}
