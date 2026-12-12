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
 * The snapshot is a recorded [GraphicsLayer], not a bitmap: the content is
 * always recorded into one of two ping-pong layers, and on a theme change
 * the layer holding the outgoing frame is frozen and faded out while the
 * content re-records into the other layer. No GPU readback, no bitmap to
 * recycle, and rapid repeated switches just swap which layer is frozen —
 * overlays never stack.
 */
internal object ThemeTransition {
    const val DURATION_MS = 340
    val Easing = FastOutSlowInEasing
}

/**
 * Identity of a theme for transition purposes: everything that changes the
 * structure of the frame (style, light/dark, glass/metro/neo/cyber flags,
 * backdrop photo). Continuous colour tweaks — custom accent, gradient
 * stops, Metro/Cyber/Neo accent picks — deliberately do not change the
 * key; the colour cross-fade alone handles those, and freezing a snapshot
 * on every slider tick would fight the user.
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
    val backdropPath: String?
)

internal fun themeTransitionKey(
    style: AppThemeStyle,
    mode: AppThemeMode,
    isDark: Boolean,
    palette: SeriePalette,
    backdropPath: String?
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
    backdropPath = backdropPath
)

internal enum class ThemeTransitionAction {
    /** Key unchanged: nothing to do. */
    None,

    /** Freeze the outgoing frame and fade it out over the new theme. */
    StartCrossfade,

    /** A fade is already running: freeze the current frame instead and restart. */
    RestartCrossfade,

    /** Transitions disabled (Reduce Motion, locked, not loaded): switch instantly. */
    SnapInstant
}

internal fun decideThemeTransition(
    keyChanged: Boolean,
    enabled: Boolean,
    fading: Boolean
): ThemeTransitionAction = when {
    !keyChanged -> ThemeTransitionAction.None
    !enabled -> ThemeTransitionAction.SnapInstant
    fading -> ThemeTransitionAction.RestartCrossfade
    else -> ThemeTransitionAction.StartCrossfade
}

/**
 * Hosts [content] and cross-fades a frozen snapshot of the outgoing frame
 * over it whenever [transitionKey] changes.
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
 */
@Composable
internal fun ThemeSnapshotCrossfade(
    transitionKey: ThemeTransitionKey,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val layerA = rememberGraphicsLayer()
    val layerB = rememberGraphicsLayer()
    var activeIsA by remember { mutableStateOf(true) }
    var frozen by remember { mutableStateOf<GraphicsLayer?>(null) }
    var lastKey by remember { mutableStateOf(transitionKey) }
    var fadeGeneration by remember { mutableIntStateOf(0) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }

    // Adjust state during composition when the key changes (the Compose
    // docs' pattern for prop-driven resets): this runs before the new
    // theme is drawn, so the active layer still holds the outgoing frame
    // when it is frozen.
    if (transitionKey != lastKey) {
        val action = decideThemeTransition(
            keyChanged = true,
            enabled = enabled,
            fading = frozen != null
        )
        lastKey = transitionKey
        when (action) {
            ThemeTransitionAction.StartCrossfade,
            ThemeTransitionAction.RestartCrossfade -> {
                frozen = if (activeIsA) layerA else layerB
                activeIsA = !activeIsA
                fadeGeneration++
            }
            ThemeTransitionAction.SnapInstant -> frozen = null
            ThemeTransitionAction.None -> Unit
        }
    }
    // Lock engaging (or Reduce Motion turning on) mid-fade drops the
    // overlay immediately, in this same composition pass.
    if (!enabled && frozen != null) {
        frozen = null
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
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                // Rotation / resize mid-fade: the frozen layer has the old
                // size; drop it rather than showing a mis-sized frame.
                if (hostSize != IntSize.Zero && size != hostSize) {
                    frozen = null
                }
                hostSize = size
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (enabled) {
                        Modifier.drawWithContent {
                            val layer = if (activeIsA) layerA else layerB
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }
        val frozenLayer = frozen
        if (enabled && frozenLayer != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = overlayAlpha.value }
                    .drawWithContent { drawLayer(frozenLayer) }
            )
        }
    }
}
