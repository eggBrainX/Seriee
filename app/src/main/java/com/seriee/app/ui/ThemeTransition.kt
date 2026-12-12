package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle

/**
 * Smooth theme switching.
 *
 * Two parts move together on the same clock:
 * 1. Every palette colour token (including gradient stops and the
 *    accent-derived primary/accent) cross-fades with one shared spec —
 *    [DURATION_MS] with [Easing] — see `animatedColors` in Theme.kt.
 *    Per-token `animateColorAsState` with an identical spec was kept over a
 *    single progress Animatable because it retargets gracefully when the
 *    target keeps moving (Theme Studio sliders, rapid accent taps); the
 *    shared spec keeps all tokens in lock-step.
 * 2. A snapshot of the outgoing frame cross-fades above the new theme, so
 *    the parts that cannot lerp — corner shapes, typography, backdrop
 *    image/gradient structure, accent singleton state — are revealed
 *    gradually instead of hard-cutting underneath the colour fade.
 *
 * The snapshot is recorded on demand, never continuously: when a
 * structural theme change is requested, `SerieeTheme` holds the outgoing
 * resolved theme applied for two frames while [ThemeSnapshotCrossfade]
 * records that frame into a [GraphicsLayer], then applies the new theme
 * and fades the frozen layer out above it. Outside that capture window
 * and the fade itself the host is a plain [Box] — no recording, no
 * offscreen composite, and both layers' display lists are discarded once
 * the fade ends, so scrolling never pays for the transition machinery.
 * (The first version recorded the content into a ping-pong layer on
 * every frame so the outgoing frame was always at hand; the perf audit
 * flagged that full-screen record+composite per frame in every theme.)
 */
internal object ThemeTransition {
    const val DURATION_MS = 340
    val Easing = FastOutSlowInEasing
}

/**
 * Identity of a theme for transition purposes: everything that changes the
 * structure of the frame (style, light/dark, glass/metro/neo/cyber flags,
 * Custom gradient on/off, high contrast, backdrop photo and its tuning).
 * Continuous colour tweaks — custom accent, gradient stops, Metro/Cyber/Neo
 * accent picks — deliberately do not change the key; the colour cross-fade
 * alone handles those, and freezing a snapshot on every slider tick would
 * fight the user. Backdrop dim/blur/opacity are quantised for the same
 * reason: crossing a quantum cross-fades, movement inside one is a small
 * instant step under the Studio slider.
 */
internal data class ThemeTransitionKey(
    val style: AppThemeStyle,
    val mode: AppThemeMode,
    val isDark: Boolean,
    val isGlass: Boolean,
    val isLiquidGlass: Boolean,
    val isMetro: Boolean,
    val isNeoBrutalist: Boolean,
    val isCyber: Boolean,
    val reduceTransparency: Boolean,
    val backdropPath: String?,
    val customGradient: Boolean = false,
    val highContrast: Boolean = false,
    /** Quantised backdrop tuning; null when no backdrop is applied. */
    val backdropDimSteps: Int? = null,
    val backdropBlurSteps: Int? = null,
    val backdropOpacitySteps: Int? = null,
    /** Path + length + mtime, so a same-path file swap still transitions. */
    val backdropIdentity: String? = null
)

internal fun themeTransitionKey(
    style: AppThemeStyle,
    mode: AppThemeMode,
    isDark: Boolean,
    palette: SeriePalette,
    backdropPath: String?,
    customGradient: Boolean = false,
    highContrast: Boolean = false,
    backdropDim: Float? = null,
    backdropBlur: Float? = null,
    backdropOpacity: Float? = null,
    backdropIdentity: String? = null
): ThemeTransitionKey = ThemeTransitionKey(
    style = style,
    mode = mode,
    isDark = isDark,
    isGlass = palette.isGlass,
    isLiquidGlass = palette.isLiquidGlass,
    isMetro = palette.isMetro,
    isNeoBrutalist = palette.isNeoBrutalist,
    isCyber = palette.isCyber,
    reduceTransparency = palette.reduceTransparency,
    backdropPath = backdropPath,
    customGradient = customGradient,
    highContrast = highContrast || palette.highContrast,
    backdropDimSteps = backdropDim?.let { kotlin.math.round(it / 0.05f).toInt() },
    backdropBlurSteps = backdropBlur?.let { kotlin.math.round(it).toInt() },
    backdropOpacitySteps = backdropOpacity?.let { kotlin.math.round(it / 0.05f).toInt() },
    backdropIdentity = backdropIdentity
)

internal enum class ThemeTransitionAction {
    /** Key unchanged: nothing to do. */
    None,

    /** A captured outgoing frame is ready: freeze it and fade it out. */
    StartCrossfade,

    /** A fade is already running: freeze the captured frame instead and restart. */
    RestartCrossfade,

    /**
     * No snapshot may be shown: transitions disabled (Reduce Motion,
     * locked, not loaded), or the key changed without a preceding capture
     * (e.g. the very first application). Switch instantly.
     */
    SnapInstant
}

internal fun decideThemeTransition(
    keyChanged: Boolean,
    enabled: Boolean,
    fading: Boolean,
    hasCapture: Boolean
): ThemeTransitionAction = when {
    !keyChanged -> ThemeTransitionAction.None
    !enabled || !hasCapture -> ThemeTransitionAction.SnapInstant
    fading -> ThemeTransitionAction.RestartCrossfade
    else -> ThemeTransitionAction.StartCrossfade
}

/**
 * Whether `SerieeTheme` must hold the outgoing resolved theme applied for
 * the capture window instead of applying the pending one immediately.
 * Only a structural change with transitions enabled is worth a snapshot;
 * everything else (colour tweaks, Reduce Motion, locked, not loaded)
 * applies at once and records nothing.
 */
/**
 * A resolved theme as applied to the composition: palette, backdrop and
 * transition key move together, so holding one of these back for the
 * capture window holds back the whole outgoing frame (shapes and
 * typography derive from the palette flags).
 */
internal data class AppliedTheme(
    val palette: SeriePalette,
    val backdrop: ThemeBackdrop?,
    val key: ThemeTransitionKey
)

internal fun shouldCaptureThemeFrame(
    enabled: Boolean,
    appliedKey: ThemeTransitionKey,
    pendingKey: ThemeTransitionKey
): Boolean = enabled && appliedKey != pendingKey

/**
 * Hosts [content] and cross-fades a frozen snapshot of the outgoing frame
 * over it whenever [transitionKey] changes.
 *
 * Capture protocol: [transitionKey] is the key of the theme *currently
 * applied* to [content]. When a structural change is pending, the caller
 * keeps the outgoing theme applied and raises [captureFrame] for two
 * frames; the host records the outgoing frame during that window. The
 * caller then applies the new theme, [transitionKey] changes, and the
 * host freezes the captured layer and fades it out. Recording therefore
 * happens only during the capture window — never while scrolling.
 *
 * Safety properties:
 * - [enabled] false (Reduce Motion, app locked, library not loaded yet)
 *   means no snapshot is ever taken and any in-flight overlay is dropped
 *   in the same composition pass — a frozen library frame can never sit
 *   above the app-lock gate.
 * - The overlay is an in-window recorded layer, not a screenshot, so
 *   FLAG_SECURE / recents blanking behaviour is untouched.
 * - Popups and dialogs live in their own windows above this host, so the
 *   Look & Feel menu stays visible (and its colours cross-fade) while the
 *   content beneath it transitions.
 * - The overlay has no pointer input and no semantics: touches and
 *   TalkBack reach the real content underneath throughout the fade.
 * - Once a fade ends (or is dropped), both layers' display lists are
 *   discarded; the layer objects are retained empty so the next
 *   transition does not reallocate them.
 */
@Composable
internal fun ThemeSnapshotCrossfade(
    transitionKey: ThemeTransitionKey,
    captureFrame: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val layerA = rememberGraphicsLayer()
    val layerB = rememberGraphicsLayer()
    var frozen by remember { mutableStateOf<GraphicsLayer?>(null) }
    var lastKey by remember { mutableStateOf(transitionKey) }
    var fadeGeneration by remember { mutableIntStateOf(0) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var clearPending by remember { mutableStateOf(false) }

    // Capture bookkeeping that only this host reads, in composition or in
    // draw; plain fields avoid snapshot writes (and recompositions) from
    // the draw phase. `captured` is set when a capture frame has actually
    // been recorded, so a key change that arrives without one (first
    // application, transitions just re-enabled) snaps instead of fading
    // a stale or empty layer.
    val capture = remember {
        object {
            var layer: GraphicsLayer? = null
            var captured: Boolean = false
            var wasCapturing: Boolean = false
        }
    }

    // Pick the capture layer when a capture window opens: never the layer
    // currently frozen as the overlay, so a rapid re-switch records the
    // current content alongside the in-flight fade and then replaces it —
    // overlays never stack.
    if (captureFrame && enabled && !capture.wasCapturing) {
        capture.layer = if (frozen === layerA) layerB else layerA
        capture.captured = false
    }
    capture.wasCapturing = captureFrame && enabled

    // Adjust state during composition when the applied key changes: this
    // runs before the new theme is drawn, and the captured layer still
    // holds the outgoing frame when it is frozen.
    if (transitionKey != lastKey) {
        val action = decideThemeTransition(
            keyChanged = true,
            enabled = enabled,
            fading = frozen != null,
            hasCapture = capture.captured
        )
        lastKey = transitionKey
        when (action) {
            ThemeTransitionAction.StartCrossfade,
            ThemeTransitionAction.RestartCrossfade -> {
                frozen = capture.layer
                capture.captured = false
                clearPending = false
                fadeGeneration++
            }
            ThemeTransitionAction.SnapInstant -> {
                frozen = null
                capture.captured = false
                clearPending = true
            }
            ThemeTransitionAction.None -> Unit
        }
    }
    // Lock engaging (or Reduce Motion turning on) mid-fade or mid-capture
    // drops the overlay and any captured frame immediately, in this same
    // composition pass.
    if (!enabled && (frozen != null || capture.captured)) {
        frozen = null
        capture.captured = false
        clearPending = true
    }

    // A fresh Animatable per fade starts at alpha 1 synchronously, so the
    // first frame of the overlay is fully opaque — no flash of the new
    // theme before the fade begins, including on rapid restarts.
    val overlayAlpha = remember(fadeGeneration) { Animatable(1f) }
    LaunchedEffect(fadeGeneration) {
        if (fadeGeneration > 0) {
            overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = ThemeTransition.DURATION_MS,
                    easing = ThemeTransition.Easing
                )
            )
            // Only reached if this fade was not superseded by a newer one
            // (a newer generation cancels this effect first).
            frozen = null
            clearPending = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                // Rotation / resize mid-fade or mid-capture: the frozen or
                // captured layer has the old size; drop it rather than
                // showing a mis-sized frame.
                if (hostSize != IntSize.Zero && size != hostSize) {
                    frozen = null
                    capture.captured = false
                    clearPending = true
                }
                hostSize = size
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    when {
                        // Capture window only: record the outgoing frame,
                        // then composite it so this frame looks unchanged.
                        captureFrame && enabled -> Modifier.drawWithContent {
                            val layer = capture.layer ?: layerA
                            // Record the frame as displayed, not just the
                            // content: on a rapid re-switch a fade is still
                            // running above the content, and freezing the
                            // content alone would pop when the blend overlay
                            // is discarded. Compositing the frozen layer at
                            // its current alpha into the capture makes the
                            // restarted fade begin from the displayed blend.
                            val overlay = frozen
                            val overlayAlphaValue = overlayAlpha.value
                            layer.record {
                                this@drawWithContent.drawContent()
                                if (overlay != null && overlayAlphaValue > 0f) {
                                    val canvas = drawContext.canvas
                                    canvas.saveLayer(
                                        Rect(0f, 0f, size.width, size.height),
                                        Paint().apply { alpha = overlayAlphaValue }
                                    )
                                    drawLayer(overlay)
                                    canvas.restore()
                                }
                            }
                            capture.captured = true
                            drawLayer(layer)
                        }
                        // One draw to discard both display lists after a
                        // fade ends or is dropped, releasing the recorded
                        // full-screen content while idle.
                        clearPending && frozen == null -> Modifier.drawWithContent {
                            layerA.record { }
                            layerB.record { }
                            clearPending = false
                            drawContent()
                        }
                        // Idle: no recording, no offscreen composite.
                        else -> Modifier
                    }
                )
        ) {
            content()
        }
        val frozenLayer = frozen
        // During a capture window the content layer already composites the
        // overlay into the recorded frame and draws that composite, so the
        // sibling overlay must not draw a second time on top of it.
        if (enabled && frozenLayer != null && !captureFrame) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = overlayAlpha.value }
                    .drawWithContent { drawLayer(frozenLayer) }
            )
        }
    }
}
