package com.seriee.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Subtle ken-burns + parallax motion for the detail poster (#451).
 *
 * The transform is deliberately tiny (max +8% scale, a few dp of
 * drift) and transform-only: it runs in a graphics layer, so there is
 * no re-layout or image re-decode per frame. Callers gate [active] on
 * the user toggle, Reduce Motion, foreground state, and whether the
 * detail sheet is actually visible; when inactive the poster is
 * completely static and no infinite transition is created.
 */

/** One frame of poster motion. Translations are fractions of poster size. */
data class PosterMotionFrame(
    val scale: Float,
    val translationXFraction: Float,
    val translationYFraction: Float
)

object PosterMotion {
    const val MAX_SCALE = 1.08f
    const val MAX_DRIFT_X = 0.03f
    const val MAX_DRIFT_Y = 0.02f
    const val CYCLE_MILLIS = 12_000

    /** Whether motion may run at all; Reduce Motion always wins. */
    fun shouldAnimate(
        enabled: Boolean,
        reduceMotion: Boolean,
        resumed: Boolean,
        previewOpen: Boolean,
        visible: Boolean = true
    ): Boolean = enabled && !reduceMotion && resumed && !previewOpen && visible

    /**
     * Motion at [progress] in 0..1 (one direction of the cycle; the
     * transition reverses it). Starts at rest (scale 1, no drift) so
     * opening the sheet never jumps, eases out to the max zoom/drift.
     */
    fun frameAt(progress: Float): PosterMotionFrame {
        val t = progress.coerceIn(0f, 1f)
        // Smoothstep so both ends of the reverse cycle are gentle.
        val eased = t * t * (3f - 2f * t)
        return PosterMotionFrame(
            scale = 1f + (MAX_SCALE - 1f) * eased,
            // Drift grows with the zoom (never ahead of it): at rest
            // there is no offset, so no background strip shows at the
            // edge (hunt4 H). The scale headroom (4% per side at full
            // zoom) always covers the 3% drift.
            translationXFraction = MAX_DRIFT_X * eased,
            translationYFraction = -MAX_DRIFT_Y * eased
        )
    }
}

/**
 * Applies the poster motion to this layout when [active]; otherwise
 * returns the modifier untouched (static poster, zero animation cost).
 */
@Composable
fun Modifier.animatedPoster(active: Boolean): Modifier {
    if (!active) return this
    val transition = rememberInfiniteTransition(label = "animatedPoster")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(PosterMotion.CYCLE_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "animatedPosterProgress"
    )
    return this.graphicsLayer {
        val frame = PosterMotion.frameAt(progress)
        scaleX = frame.scale
        scaleY = frame.scale
        translationX = frame.translationXFraction * size.width
        translationY = frame.translationYFraction * size.height
    }
}
