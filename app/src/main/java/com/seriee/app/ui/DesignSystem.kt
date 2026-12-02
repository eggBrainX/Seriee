package com.seriee.app.ui

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import com.seriee.app.data.WatchStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    /** Toggle/switch/chip selection: fast, with a slight overshoot. */
    val Snappy = spring<Float>(dampingRatio = 0.80f, stiffness = 700f)

    /** Dismiss/exit: no bounce, deliberately faster than the entrance. */
    val Exit = spring<Float>(dampingRatio = 1.0f, stiffness = 600f)

    /** After a drag is released: follows the finger's velocity. */
    val Release = spring<Float>(dampingRatio = 0.85f, stiffness = 300f)

    fun <T> standard(): SpringSpec<T> = spring(dampingRatio = 0.825f, stiffness = 130.5f)
    fun <T> heroCard(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 157.9f)
    fun <T> sheetPresent(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 380f)
    fun <T> dialogPop(): SpringSpec<T> = spring(dampingRatio = 0.75f, stiffness = 500f)
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = 0.80f, stiffness = 700f)
    fun <T> exit(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 600f)
    fun <T> release(): SpringSpec<T> = spring(dampingRatio = 0.85f, stiffness = 300f)
}

/** True when the user has NOT turned off system animations. Read once, in composition. */
@Composable
fun rememberMotionEnabled(): Boolean {
    val ctx = LocalContext.current
    return remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/** Pick the given spec, or snap() when system animations are off. */
@Composable
fun <T> motion(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
    if (rememberMotionEnabled()) spec else snap()

// ---------------------------------------------------------------------------
// Phase 4 EXPERIMENT: poster hero transitions (card -> Detail).
//
// THE SWITCH: [HeroDetailExperiment.enabled]. While it is false, Detail
// keeps its ModalBottomSheet host, no shared elements are
// registered anywhere, and this whole section is inert. Turning it on makes
// SerieeApp root a SharedTransitionLayout, hands Detail an in-tree overlay
// host (a ModalBottomSheet lives in a separate window, which shared
// elements cannot cross), and lets card posters fly to the Detail poster.
//
// The scope reaches the deep card composables through a composition local
// because animation 1.7.2 has no LocalSharedTransitionScope of its own and
// threading the scope through every screen/card signature would be far
// more invasive. Same reasoning for the open-detail id, which drives the
// caller-managed visibility of the card posters.
// ---------------------------------------------------------------------------

/** Phase 4 experiment switch. See the block comment above. Enabled on the
 * feature/ios-motion-phase4 experiment branch so the hero flight can be
 * evaluated on device; set to false to return Detail to its sheet host. */
object HeroDetailExperiment {
    var enabled = true
}

/** The app's [SharedTransitionScope], provided by SerieeApp (Phase 4). */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * Id of the item whose Detail is open, or null. Provided by SerieeApp;
 * only non-null while the Phase 4 experiment is enabled. Card posters use
 * it to hand their visibility to the Detail poster (and back).
 */
val LocalOpenDetailId = compositionLocalOf<String?> { null }

/**
 * Which surface opened the current Detail ("progress" / "library"), or
 * null when Detail was opened from somewhere without a hero poster
 * (Insights, Calendar, notifications, widgets). Provided by SerieeApp.
 *
 * Shared-element keys are namespaced per surface because the same item
 * can be composed on two pager pages at once (pager keeps +/-1 pages
 * alive): two posters sharing ONE key, both visible, made the shared
 * transition scope animate between them forever — the app never went
 * idle and the MainActivityLaunchTest suite timed out (CI run
 * 46870961874). With per-surface keys at most one card ever matches
 * the Detail poster.
 */
val LocalHeroSurface = compositionLocalOf<String?> { null }

/**
 * Phase 4: tags a card poster as the shared element for item [itemId] on
 * surface [surface] (key "poster-<surface>-<itemId>") using
 * caller-managed visibility, so it can live in pager pages and lazy
 * lists that have no AnimatedVisibilityScope. Keys are per-surface —
 * see [LocalHeroSurface] for why a bare item key deadlocks the scope.
 *
 * Returns the receiver unchanged when the experiment is off, when no
 * [SharedTransitionScope] is in the tree, or when system animations are
 * off (the transition then degrades to a plain cut, per the motion
 * rules). Neo-Brutalism gets the critically damped Exit bounds transform
 * instead of the HeroCard spring (no overshoot, rule 5).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.heroPoster(surface: String, itemId: String, visible: Boolean): Modifier =
    heroPosterKey("poster-$surface-$itemId", visible)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.heroPosterKey(key: String, visible: Boolean): Modifier {
    if (!HeroDetailExperiment.enabled) return this
    val scope = LocalSharedTransitionScope.current ?: return this
    if (!rememberMotionEnabled()) return this
    val p = LocalPalette.current
    val state = with(scope) { rememberSharedContentState(key = key) }
    val boundsTransform = BoundsTransform { _, _ ->
        if (p.isNeoBrutalist) MotionTokens.exit() else MotionTokens.heroCard()
    }
    return with(scope) {
        sharedElementWithCallerManagedVisibility(
            sharedContentState = state,
            visible = visible,
            boundsTransform = boundsTransform
        )
    }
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
        animationSpec = SerieeMotion.PressSpring,
        label = "pressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Press feedback for text-only / background-less buttons (the iOS text-button
 * behaviour): dims toward [pressedAlpha] while pressed instead of scaling.
 * Draw-phase only (graphicsLayer), mirroring [pressScale].
 */
@Composable
fun Modifier.pressDim(
    interactionSource: MutableInteractionSource,
    pressedAlpha: Float = 0.7f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (pressed) pressedAlpha else 1f,
        animationSpec = motion(MotionTokens.Snappy),
        label = "pressDim"
    )
    return this.graphicsLayer {
        this.alpha = alpha
    }
}

/**
 * Light selection tick ([HapticFeedbackType.TextHandleMove]) debounced to at
 * most one per 60 ms, for toggles, chips/segments, steppers and star ratings.
 * Returns the trigger lambda; call it from the selection/press handler only,
 * never from a scroll callback.
 */
@Composable
fun rememberDebouncedTick(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    var lastTickMs by remember { mutableLongStateOf(0L) }
    return {
        val now = SystemClock.uptimeMillis()
        if (now - lastTickMs >= 60L) {
            lastTickMs = now
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
}

/**
 * [DropdownMenu] with an iOS context-menu pop: the content scales 0.85 -> 1
 * while fading in with [MotionTokens.MenuPop], its transform origin at the
 * top centre, toward the anchor that opened it. Material 3 runs its own
 * popup animation on the menu surface and exposes no way to disable it, so
 * the pop is applied to the content and the two overlap into one quick pop.
 *
 * Neo-Brutalism keeps its tegas character: the overshooting MenuPop is
 * swapped for the critically damped [MotionTokens.Exit]. With system
 * animations off, the content snaps in. Every shape/colour/elevation/border
 * parameter is forwarded to [DropdownMenu] untouched.
 */
@Composable
fun SerieeDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape,
    containerColor: Color,
    tonalElevation: Dp,
    shadowElevation: Dp,
    border: BorderStroke?,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        scrollState = scrollState,
        properties = properties,
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border
    ) {
        SerieeMenuPopContent(content)
    }
}

/**
 * Same pop as [SerieeDropdownMenu], but keeps Material's default menu
 * surface styling (for call sites that never customised it).
 */
@Composable
fun SerieeDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier
    ) {
        SerieeMenuPopContent(content)
    }
}

@Composable
private fun SerieeMenuPopContent(content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val motionOn = rememberMotionEnabled()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = when {
                !motionOn -> snap()
                p.isNeoBrutalist -> MotionTokens.Exit
                else -> MotionTokens.MenuPop
            }
        )
    }
    Column(
        Modifier.graphicsLayer {
            val t = progress.value
            scaleX = 0.85f + 0.15f * t
            scaleY = 0.85f + 0.15f * t
            alpha = t
            transformOrigin = TransformOrigin(0.5f, 0f)
        }
    ) {
        content()
    }
}

/**
 * Staggered fade for dropdown menu items: item [index] fades in 20 ms after
 * the previous one, capped at 6 items, iOS context-menu style. Alpha only,
 * so it costs no layout. Menu content composes fresh on every open, which
 * replays the cascade.
 */
@Composable
fun Modifier.menuItemEntrance(index: Int): Modifier {
    val motionOn = rememberMotionEnabled()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (motionOn) {
            tween(
                durationMillis = 140,
                delayMillis = index.coerceAtMost(5) * 20,
                easing = SerieeMotion.StandardEasing
            )
        } else {
            snap()
        },
        label = "menuItemEntrance"
    )
    return this.graphicsLayer {
        this.alpha = alpha
    }
}

/**
 * A [Dialog] with an iOS-style entrance and exit: the content scales
 * 0.92 -> 1 while fading in with [MotionTokens.DialogPop], and on dismiss
 * it plays the [MotionTokens.Exit] animation BEFORE the dialog actually
 * closes, so back/scrim dismissals never vanish mid-frame.
 *
 * Two usage shapes:
 * - Self-managed ([visible] left at its default true): compose it exactly
 *   where a raw [Dialog] used to be. Dismiss requests are intercepted, and
 *   [content] receives a `dismiss` lambda for its own close buttons that
 *   runs the same animated exit before [onDismissRequest] fires.
 * - State-driven ([visible] bound to external state): flipping [visible] to
 *   false plays the exit before the dialog leaves composition.
 *
 * Neo-Brutalism stays tegas: its entrance uses the critically damped
 * [MotionTokens.Exit] instead of the overshooting DialogPop. With system
 * animations off, both directions snap.
 */
@Composable
fun SerieeDialogTransition(
    visible: Boolean = true,
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable (dismiss: () -> Unit) -> Unit
) {
    val p = LocalPalette.current
    val motionOn = rememberMotionEnabled()
    val enterSpec: FiniteAnimationSpec<Float> = when {
        !motionOn -> snap()
        p.isNeoBrutalist -> MotionTokens.Exit
        else -> MotionTokens.DialogPop
    }
    val exitSpec: FiniteAnimationSpec<Float> = if (motionOn) MotionTokens.Exit else snap()

    var composed by remember { mutableStateOf(visible) }
    var dismissing by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val dismiss: () -> Unit = {
        if (!dismissing && composed) {
            dismissing = true
            scope.launch {
                progress.animateTo(0f, animationSpec = exitSpec)
                composed = false
                onDismissRequest()
            }
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            dismissing = false
            composed = true
            progress.animateTo(1f, animationSpec = enterSpec)
        } else if (composed && !dismissing) {
            dismissing = true
            progress.animateTo(0f, animationSpec = exitSpec)
            composed = false
        }
    }

    if (composed) {
        Dialog(onDismissRequest = dismiss, properties = properties) {
            Box(
                Modifier.graphicsLayer {
                    val t = progress.value
                    val settle = 0.92f + 0.08f * t
                    scaleX = settle
                    scaleY = settle
                    alpha = t
                }
            ) {
                content(dismiss)
            }
        }
    }
}

/**
 * Keys of one-shot entrances that have already played this session. Lazy
 * items are disposed when they scroll off screen and recomposed when they
 * return; without this record the entrance would replay on every return.
 */
private val playedEntrances = mutableSetOf<Any>()

/**
 * One-shot staggered entrance for list/grid items: fades in while rising a
 * few dp, delayed by position (capped) so items cascade instead of popping.
 * The rise runs on the Standard spring, the fade on a short 220 ms tween.
 * Plays only ONCE per [key] (the item [index] when no key is given):
 * scrolling an item off and back does not replay it.
 */
@Composable
fun Modifier.staggeredEntrance(index: Int, key: Any? = null): Modifier {
    val entranceKey = key ?: index
    var shown by remember { mutableStateOf(entranceKey in playedEntrances) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(index.coerceAtMost(8) * 30L)
            playedEntrances += entranceKey
            shown = true
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = motion(tween(durationMillis = 220)),
        label = "entranceAlpha"
    )
    val rise by animateFloatAsState(
        targetValue = if (shown) 0f else 1f,
        animationSpec = motion(MotionTokens.Standard),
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
    withBorder: Boolean = true
): Modifier = composed {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        val bgColor = (tint ?: p.card).let {
            if (it.alpha < 0.99f) it.copy(alpha = 1f) else it
        }
        return@composed this.neoBrutalist(
            backgroundColor = bgColor,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = if (withBorder) 2.5.dp else 0.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp
        )
    }

    val resolvedTint = tint ?: if (p.isGlass) {
        if (p.isLight) Color.White.copy(alpha = 0.56f)
        else Color(0xFF0E1729).copy(alpha = 0.62f)
    } else {
        p.card
    }
    val surface = if (p.isGlass) resolvedTint.compositeOver(p.bg.copy(alpha = 0.35f)) else resolvedTint

    this
        .then(
            if (elevated && p.isGlass) Modifier.shadow(8.dp, shape, clip = false) else Modifier
        )
        .clip(shape)
        .background(surface)
        .then(
            if (p.isGlass && withHighlight) {
                Modifier.drawWithCache {
                    val sheen = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (p.isLight) 0.34f else 0.14f),
                        0.45f to Color.White.copy(alpha = if (p.isLight) 0.06f else 0.02f),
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

/** Translucent floating chrome (nav bar, top bar) or Neo-Brutalist solid chrome. */
fun Modifier.glassChrome(
    p: SeriePalette,
    shape: Shape
): Modifier = composed {
    // Metro chrome is a flat solid bar: no border, no shadow, no glass.
    if (p.isMetro) return@composed this.background(p.surface)
    if (p.isNeoBrutalist) {
        return@composed this.neoBrutalist(
            backgroundColor = p.surface,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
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
        withBorder = true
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
 * The cached base gradient + luminous orbs live on [modifier] (the captured
 * [LayerBackdrop]) so glass cards never re-blur every idle frame. When
 * [SeriePalette.animatedGradient] is active, a lightweight GPU-translated glow
 * layer drifts smoothly above it without invalidating the backdrop cache.
 */
@Composable
fun SerieeBackground(p: SeriePalette, modifier: Modifier = Modifier) {
    val gradient = p.gradient
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(p.bg)
                .then(
                    if (gradient != null && !p.isNeoBrutalist) {
                        Modifier.drawWithCache {
                            val linear = Brush.linearGradient(colors = gradient)
                            val orbA = if (p.isGlass) {
                                Brush.radialGradient(
                                    colors = listOf(
                                        p.primary.copy(alpha = if (p.isLight) 0.28f else 0.32f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.22f, size.height * 0.16f),
                                    radius = size.width * 0.65f
                                )
                            } else null
                            val orbB = if (p.isGlass) {
                                Brush.radialGradient(
                                    colors = listOf(
                                        p.accent.copy(alpha = if (p.isLight) 0.22f else 0.24f),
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
                                            alpha = if (p.isLight) 0.26f else 0.30f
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

        if (gradient != null && !p.isNeoBrutalist && p.animatedGradient && p.isGlass) {
            val transition = rememberInfiniteTransition(label = "liquidBackground")
            val drift by transition.animateFloat(
                initialValue = -1f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 14_000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "liquidDrift"
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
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
                shadowColor = NeoBrutalistColors.Black,
                borderWidth = 2.5.dp,
                shadowOffset = 4.dp,
                cornerRadius = 8.dp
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
    Row(
        Modifier.fillMaxWidth(),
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
                    fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = p.muted
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun IconPillButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    tint: Color? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = modifier.size(44.dp),
            onClick = onClick,
            role = Role.Button,
            backgroundColor = NeoBrutalistColors.OffWhite,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
            cornerRadius = 8.dp,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                // OffWhite is a light surface even in dark Neo-Brutalism, so the
                // palette's light text colour would be almost invisible here.
                tint = tint ?: NeoBrutalistColors.Black,
                modifier = Modifier.size(18.dp)
            )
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
                .size(38.dp)
                .metroTilt(metroInteraction)
                .clip(TrueCircleShape)
                .background(if (metroPressed) ring else Color.Transparent)
                .border(2.dp, ring, TrueCircleShape)
                .clickable(
                    interactionSource = metroInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (metroPressed) p.bg else ring,
                modifier = Modifier.size(18.dp)
            )
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = SerieeMotion.SnappySpring,
        label = "iconPillScale"
    )
    Box(
        modifier = modifier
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
                chromaticAberration = false
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint ?: p.text.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    showChevron: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint ?: p.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            fontSize = 14.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
            color = p.text,
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            Text(
                value,
                fontSize = 11.sp,
                fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(4.dp))
        }
        if (showChevron) {
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = if (p.isNeoBrutalist) p.text else p.muted, modifier = Modifier.size(18.dp))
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
            backgroundColor = if (selected) NeoBrutalistColors.Yellow else p.surface,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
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
        animationSpec = tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing),
        label = "radioTint"
    )
    val cardShape = SerieeShape.field
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(tintColor)
            .border(
                width = if (selected) 1.dp else if (p.isGlass) 0.75.dp else 1.dp,
                color = if (selected) p.primary.copy(alpha = 0.65f) else p.border,
                shape = cardShape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (selected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) p.primary else p.muted,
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
    val tick = rememberDebouncedTick()
    val animatedIndex by animateFloatAsState(
        targetValue = selected.coerceIn(0, labels.lastIndex).toFloat(),
        animationSpec = motion(MotionTokens.Snappy),
        label = "segmentedTabIndex"
    )
    // Spec for the active label's pop (see the tab rows below).
    val tabPopSpec = motion(MotionTokens.Press)

    if (p.isNeoBrutalist) {
        val neoContainerModifier = modifier
            .fillMaxWidth()
            .neoBrutalist(
                backgroundColor = p.chip,
                borderColor = p.border,
                shadowColor = NeoBrutalistColors.Black,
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
                        val tabWidth = size.width / labels.size
                        val left = tabWidth * animatedIndex
                        val corner = CornerRadius(6.dp.toPx())
                        drawRoundRect(
                            color = NeoBrutalistColors.Yellow,
                            topLeft = Offset(left, 0f),
                            size = Size(tabWidth, size.height),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = NeoBrutalistColors.Black,
                            topLeft = Offset(left, 0f),
                            size = Size(tabWidth, size.height),
                            cornerRadius = corner,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                labels.forEachIndexed { index, label ->
                    val active = index == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(pillShape)
                            .selectable(selected = active, role = Role.Tab) {
                                if (index != selected) tick()
                                onSelect(index)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (active) NeoBrutalistColors.Black else p.text,
                            maxLines = 1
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
            .clip(SerieeShape.pill)
            .background(containerTint)
            .themedBorder(p, SerieeShape.pill, width = if (p.isGlass) 0.75.dp else 1.dp)
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val tabWidth = size.width / labels.size
                    val left = tabWidth * animatedIndex
                    val corner = if (p.isMetro) CornerRadius.Zero else CornerRadius(size.height / 2f)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(listOf(p.primary, p.accent)),
                        topLeft = Offset(left, 0f),
                        size = Size(tabWidth, size.height),
                        cornerRadius = corner
                    )
                    if (p.isGlass) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.45f),
                            topLeft = Offset(left, 0f),
                            size = Size(tabWidth, size.height),
                            cornerRadius = corner,
                            style = Stroke(width = 0.75.dp.toPx())
                        )
                    }
                }
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                val textColor by animateColorAsState(
                    targetValue = if (active) p.onAccent else p.muted,
                    animationSpec = tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing),
                    label = "segText_$index"
                )
                val tabInteraction = remember { MutableInteractionSource() }
                // iOS-motion phase 2: when a tab becomes active its label
                // pops (1.12 -> 1 on the Press spring). SegmentedTabs has no
                // icons, so the label is the popping element. The effect's
                // first run only records state — the initially active tab
                // must not pop on mount.
                // (Neo-Brutalist branch above has no pop: no overshoot there.)
                val labelPop = remember { Animatable(1f) }
                var effectSeen by remember { mutableStateOf(false) }
                LaunchedEffect(active) {
                    val isFirstRun = !effectSeen
                    effectSeen = true
                    if (active) {
                        if (!isFirstRun) {
                            labelPop.snapTo(1.12f)
                            labelPop.animateTo(1f, animationSpec = tabPopSpec)
                        }
                    } else {
                        labelPop.snapTo(1f)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(SerieeShape.pill)
                        .pressScale(tabInteraction, pressedScale = 0.94f)
                        .selectable(
                            selected = active,
                            role = Role.Tab,
                            interactionSource = tabInteraction,
                            indication = null
                        ) {
                            if (index != selected) tick()
                            onSelect(index)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            scaleX = labelPop.value
                            scaleY = labelPop.value
                        }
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
            shadowColor = NeoBrutalistColors.Black,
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
        animationSpec = SerieeMotion.SnappySpring,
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
                withBorder = true
            )
            .then(
                if (enabled && gradient) {
                    Modifier.background(
                        Brush.horizontalGradient(
                            listOf(
                                p.primary.copy(alpha = if (p.isGlass) 0.68f else 1f),
                                p.accent.copy(alpha = if (p.isGlass) 0.68f else 1f)
                            )
                        )
                    )
                } else Modifier
            )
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
            text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) p.onAccent else p.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            onClick = onClick,
            role = Role.Button,
            backgroundColor = p.surface,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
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
                color = p.text
            )
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = SerieeMotion.SnappySpring,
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
                chromaticAberration = false
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.text)
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    hint: String,
    ctaLabel: String? = null,
    onCta: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    mascot: Boolean = false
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
            if (mascot) {
                SerieeMascot()
            } else {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .neoBrutalist(
                            backgroundColor = NeoBrutalistColors.SkyBlue,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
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
                    shadowColor = NeoBrutalistColors.Black,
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
            return
        }
        if (mascot) {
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
                        elevated = true
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(28.dp))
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
                        elevated = p.isGlass
                    )
                    .clickable(onClick = onCta)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(ctaLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.onAccent)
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
            .size(width = if (p.isNeoBrutalist) 48.dp else 40.dp, height = if (p.isNeoBrutalist) 6.dp else 5.dp)
            .clip(RoundedCornerShape(if (p.isNeoBrutalist) 2.dp else 50.dp))
            .background(
                when {
                    p.isNeoBrutalist -> p.border
                    p.isGlass -> Color.White.copy(alpha = if (p.isLight) 0.7f else 0.35f)
                    else -> p.border
                }
            )
    )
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
            shadowColor = NeoBrutalistColors.Black,
            height = height ?: 13.dp
        )
        return
    }
    val clamped = fraction.coerceIn(0f, 1f)
    // Phase 3.3: the fill runs on the Standard spring, routed through
    // motion() so it snaps instead of animating when system animations
    // are off. (SerieeMotion.SmoothSpring was the same spring, unrouted.)
    val animatedFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = motion(MotionTokens.Standard),
        label = "progressFill"
    )
    val resolvedTrack = track ?: if (p.isGlass) {
        if (p.isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f)
    } else p.chip
    val fillColors = colors ?: listOf(p.primary, p.accent)
    val pillShape = RoundedCornerShape(50)
    Box(
        modifier = modifier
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

/**
 * iOS rubber-band curve (Phase 3.2): maps a raw overscroll distance to the
 * visual offset. The curve is the WebKit/iOS form — the offset grows with an
 * initial slope of [RUBBER_BAND_FACTOR] and asymptotically approaches
 * `RUBBER_BAND_FACTOR * limitPx`, so the content can never be dragged
 * further than that no matter how hard the user pulls. It is an odd
 * function: negative distances mirror positive ones. Pure and allocation
 * free; unit-tested in MotionMathTest.
 */
fun rubberBandOffset(distancePx: Float, limitPx: Float): Float {
    if (limitPx <= 0f || distancePx == 0f) return 0f
    val d = kotlin.math.abs(distancePx)
    // Algebraically limitPx * (1 - 1 / (d / limitPx + 1)); written as
    // d / (1 + d / limitPx) to avoid catastrophic cancellation when
    // d << limitPx (the 1 - 1/(1 + tiny) form loses the small distance
    // in float32 and the initial slope came out ~1.5% high).
    val curved = d / (1f + d / limitPx)
    return kotlin.math.sign(distancePx) * RUBBER_BAND_FACTOR * curved
}

/** Initial resistance of the rubber band: how much of a small drag shows. */
const val RUBBER_BAND_FACTOR = 0.55f

/**
 * Inverse of [rubberBandOffset] for a positive visual offset, used to keep
 * the raw overscroll distance in sync while the band springs back.
 */
private fun rubberBandRaw(visualPx: Float, limitPx: Float): Float {
    val maxVisual = RUBBER_BAND_FACTOR * limitPx
    val v = visualPx.coerceIn(0f, maxVisual * 0.999f)
    return v * limitPx / (maxVisual - v)
}

/**
 * Shared state machine for the rubber band: a raw overscroll distance
 * (what the finger actually pulled past the edge) and its curved visual
 * offset via [rubberBandOffset]. One core drives both the
 * [OverscrollEffect] implementation and the nested-scroll delivery below.
 */
private class RubberBandCore {
    /** Raw distance pulled past the edge, px, signed (down = positive). */
    var rawPx = 0f
        private set

    /** Curved visual offset, px — snapshot state, read in draw lambdas. */
    var visualPx by mutableFloatStateOf(0f)
        private set

    /** Last viewport height seen at draw time; the band's limit. */
    var viewportPx = 0f

    private fun limitPx(): Float = if (viewportPx > 0f) viewportPx else 1200f

    private fun updateVisual() {
        visualPx = rubberBandOffset(rawPx, limitPx())
    }

    /**
     * Scrolling back against an active band pays the band back first.
     * Returns how much of [deltaY] the band consumed (signed like [deltaY]).
     */
    fun payback(deltaY: Float): Float {
        if (rawPx == 0f || kotlin.math.sign(deltaY) == kotlin.math.sign(rawPx)) return 0f
        val amount = minOf(kotlin.math.abs(deltaY), kotlin.math.abs(rawPx))
        rawPx -= kotlin.math.sign(rawPx) * amount
        updateVisual()
        return kotlin.math.sign(deltaY) * amount
    }

    /** Leftover delta at an edge feeds the band. */
    fun feed(leftoverY: Float) {
        if (leftoverY == 0f) return
        rawPx += leftoverY
        updateVisual()
    }

    /** Springs the band home with [MotionTokens.OverscrollReturn]. */
    suspend fun springBack() {
        if (rawPx == 0f) return
        val startSign = kotlin.math.sign(rawPx)
        animate(
            initialValue = visualPx,
            targetValue = 0f,
            initialVelocity = 0f,
            animationSpec = MotionTokens.OverscrollReturn
        ) { value, _ ->
            visualPx = value
            rawPx = startSign * rubberBandRaw(kotlin.math.abs(value), limitPx())
        }
        rawPx = 0f
        visualPx = 0f
    }
}

/**
 * Phase 3.2: the rubber band as an [OverscrollEffect], implemented against
 * the foundation 1.7 API shipped in BOM 2024.09.00 (verified from the
 * published 1.7.2 sources: applyToFling returns Unit and the visual hook
 * is `effectModifier`; the DelegatableNode `node` property only exists in
 * newer versions).
 *
 * WIRING NOTE: on this BOM the lazy layouts and verticalScroll wire the
 * platform effect internally — the internal scrollingContainer hardcodes
 * ScrollableDefaults.overscrollEffect() — and [Modifier.overscroll] only
 * renders the effect's modifier; it is never fed scroll/fling events. So
 * no LazyColumn in the app can drive this class today. The screens use
 * [rubberBandOverscroll] (same core, same curve, stable nested-scroll
 * API) until a BOM whose lazy layouts accept a custom effect; any future
 * surface built on Modifier.scrollable(overscrollEffect = ...) can take
 * this class as-is.
 */
@OptIn(ExperimentalFoundationApi::class)
class SerieeRubberBandOverscrollEffect : OverscrollEffect {
    private val core = RubberBandCore()

    override val isInProgress: Boolean
        get() = core.visualPx != 0f

    override val effectModifier: Modifier = Modifier.graphicsLayer {
        core.viewportPx = size.height.toFloat()
        translationY = core.visualPx
    }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset
    ): Offset {
        if (source != NestedScrollSource.UserInput) return performScroll(delta)
        val paybackY = core.payback(delta.y)
        val remaining = Offset(delta.x, delta.y - paybackY)
        val consumed = performScroll(remaining)
        val leftoverY = remaining.y - consumed.y
        // The band eats whatever the scroll could not: that is the pull
        // past the edge.
        core.feed(leftoverY)
        return Offset(consumed.x, paybackY + consumed.y + leftoverY)
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity
    ) {
        performFling(velocity)
        core.springBack()
    }
}

/**
 * Factory for [SerieeRubberBandOverscrollEffect]: null under
 * Neo-Brutalism (tegas — no rubber band, rule 5) or when system
 * animations are off, so callers can fall back to the platform effect.
 * See the wiring note on the class for why the screens do not use this
 * yet on BOM 2024.09.00.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberRubberBandOverscrollEffect(): OverscrollEffect? {
    val p = LocalPalette.current
    val motionEnabled = rememberMotionEnabled()
    val effect = remember { SerieeRubberBandOverscrollEffect() }
    return if (p.isNeoBrutalist || !motionEnabled) null else effect
}

/**
 * Phase 3.2 delivery on this BOM: the iOS rubber band for the main lazy
 * lists/grids, driven through the stable nested-scroll API (the only
 * public channel that actually receives a lazy layout's unconsumed
 * deltas on foundation 1.7 — see the wiring note on
 * [SerieeRubberBandOverscrollEffect]). Unconsumed drag deltas at an edge
 * feed the band, scrolling back pays it back before the list moves, and
 * the release fling springs it home with
 * [MotionTokens.OverscrollReturn]. The translation is read from snapshot
 * state inside the graphicsLayer (draw phase only). Neo-Brutalism and
 * system-animations-off return the modifier untouched, keeping the
 * platform behaviour.
 */
@Composable
fun Modifier.rubberBandOverscroll(): Modifier {
    val p = LocalPalette.current
    val motionEnabled = rememberMotionEnabled()
    val core = remember { RubberBandCore() }
    val connection = remember(core) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val consumedY = core.payback(available.y)
                return if (consumedY != 0f) Offset(0f, consumedY) else Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) {
                    return Offset.Zero
                }
                core.feed(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity {
                core.springBack()
                return Velocity.Zero
            }
        }
    }
    if (p.isNeoBrutalist || !motionEnabled) return this
    return this
        .graphicsLayer {
            core.viewportPx = size.height.toFloat()
            translationY = core.visualPx
        }
        .nestedScroll(connection)
}

/**
 * Phase 3.1 (Option A): the "content catches up" settle for a
 * [androidx.compose.material3.ModalBottomSheet]'s content. The sheet itself
 * keeps M3's own presentation; this modifier only lags the CONTENT inside
 * it: while the sheet is arriving the content fades in and sits up to
 * 10 dp low, settling as the sheet lands, and while the user drags the
 * sheet down the content trails the drag by a few dp before catching up.
 *
 * The drag trail reads [SheetState.requireOffset] inside the graphicsLayer
 * lambda (draw phase, where the sheet is laid out); if the offset is not
 * available yet the effect degrades to the presence fade alone. The
 * expanded "rest" offset is calibrated from the sheet's own settled state,
 * never hardcoded. Neo-Brutalism swaps the SheetPresent spring for the
 * critically damped Exit (no overshoot, rule 5); with system animations
 * off, [motion] snaps and the content is simply there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Modifier.sheetContentSettle(sheetState: SheetState): Modifier {
    val p = LocalPalette.current
    val enterSpec = motion(
        if (p.isNeoBrutalist) MotionTokens.Exit else MotionTokens.SheetPresent
    )
    val exitSpec = motion(MotionTokens.Exit)
    val settle = remember { Animatable(0f) }
    // Presence follows the sheet's anchor state: not-Hidden runs the
    // settle in, Hidden runs it back out.
    LaunchedEffect(sheetState) {
        snapshotFlow { sheetState.currentValue }.collect { value ->
            if (value != SheetValue.Hidden) {
                settle.animateTo(1f, enterSpec)
            } else {
                settle.animateTo(0f, exitSpec)
            }
        }
    }
    // Calibrate the expanded rest offset: while the sheet's value and
    // target are both Expanded, keep taking the live offset — the last
    // value before the animation stops is the true anchor, so the drag
    // trail below has an exact zero point.
    var restOffsetPx by remember { mutableFloatStateOf(Float.NaN) }
    LaunchedEffect(sheetState) {
        snapshotFlow {
            if (sheetState.currentValue == SheetValue.Expanded &&
                sheetState.targetValue == SheetValue.Expanded
            ) {
                runCatching { sheetState.requireOffset() }.getOrNull()
            } else {
                null
            }
        }.collect { offset ->
            if (offset != null) restOffsetPx = offset
        }
    }
    val maxShiftPx = with(LocalDensity.current) { 10.dp.toPx() }
    val lagRangePx = with(LocalDensity.current) { 120.dp.toPx() }
    return this.graphicsLayer {
        val presence = settle.value
        var shift = (1f - presence) * maxShiftPx
        val rest = restOffsetPx
        if (!rest.isNaN()) {
            val offset = runCatching { sheetState.requireOffset() }.getOrNull()
            if (offset != null) {
                val drag = ((offset - rest) / lagRangePx).coerceIn(0f, 1f)
                shift += drag * maxShiftPx * 0.6f
            }
        }
        translationY = shift
        alpha = 0.55f + 0.45f * presence
    }
}

/**
 * Phase 3.3: a count that rolls vertically when it changes — the watched
 * episode number next to the episode stepper. Increments roll the new
 * value in from below (odometer direction), decrements from above; the
 * travel is a short 12 dp with a fade, on the Snappy spring via [motion].
 * Neo-Brutalism uses the critically damped Exit instead (no overshoot).
 * [content] receives the count being displayed, so during the transition
 * the outgoing and incoming values each render their own text.
 */
@Composable
fun AnimatedRollingCount(
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit
) {
    val p = LocalPalette.current
    val slideSpec = motion(
        if (p.isNeoBrutalist) MotionTokens.exit<IntOffset>() else MotionTokens.snappy<IntOffset>()
    )
    val fadeSpec = motion(tween<Float>(150))
    val slidePx = with(LocalDensity.current) { 12.dp.roundToPx() }
    AnimatedContent(
        targetState = count,
        modifier = modifier,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically(slideSpec) { if (up) slidePx else -slidePx } + fadeIn(fadeSpec)) togetherWith
                (slideOutVertically(slideSpec) { if (up) -slidePx else slidePx } + fadeOut(fadeSpec))
        },
        label = "rollingCount"
    ) { value ->
        content(value)
    }
}

/**
 * Phase 3.3: star-rating pop. Returns one [Animatable] per star; when
 * [rating] increases, each newly filled star snaps small and springs back
 * to full size with the Press spring, staggered 30 ms per star so the fill
 * sweeps across. Decreases and the initial composition never pop. Read the
 * values inside a graphicsLayer lambda (draw phase). Neo-Brutalism uses
 * the critically damped Exit — the star grows firmly, without overshoot.
 */
@Composable
fun rememberStarPops(rating: Int, maxStars: Int): List<Animatable<Float, AnimationVector1D>> {
    val p = LocalPalette.current
    val popSpec = motion(if (p.isNeoBrutalist) MotionTokens.Exit else MotionTokens.Press)
    val pops = remember(maxStars) { List(maxStars) { Animatable(1f) } }
    var lastRating by remember { mutableIntStateOf(rating) }
    LaunchedEffect(rating) {
        val prev = lastRating
        lastRating = rating
        if (rating > prev) {
            for (i in (prev + 1)..rating.coerceAtMost(maxStars)) {
                val anim = pops[i - 1]
                launch {
                    delay((i - prev - 1) * 30L)
                    anim.snapTo(0.5f)
                    anim.animateTo(1f, popSpec)
                }
            }
        }
    }
    return pops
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
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    stringResource(status.labelRes).uppercase(),
                    style = MetroLabelStyle,
                    fontSize = 10.sp,
                    color = Color.White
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
                Icon(Icons.Filled.Check, contentDescription = null, tint = color, modifier = Modifier.size(10.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text(
                stringResource(status.labelRes),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        }
    }
}
