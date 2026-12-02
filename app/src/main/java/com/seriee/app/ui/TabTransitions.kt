package com.seriee.app.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs

/**
 * "Depth Glide" — the tab transition for every theme except Metro.
 *
 *  - Incoming page slides at full speed, outgoing page trails at ~78% (parallax).
 *  - Pages shrink slightly (to 95%) and softly fade (to 55%) while in motion.
 *  - Settle is a critically-damped spring: no bounce, no overshoot.
 *
 * Runs entirely inside graphicsLayer (draw phase): no recomposition,
 * no offscreen layers.
 */
fun Modifier.depthGlide(pagerState: PagerState, page: Int): Modifier =
    graphicsLayer {
        // 0 = settled page, -1 / +1 = right / left neighbour.
        val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
        val a = abs(offset).coerceIn(0f, 1f)

        // The pager already moves the page by -offset * width;
        // adding back a fraction of it makes the page move slower (parallax).
        translationX = size.width * offset * PARALLAX

        val s = 1f - a * 0.05f
        scaleX = s
        scaleY = s
        alpha = 1f - a * 0.45f
    }

/**
 * Neo-brutalist variant: hard-edged themes should not fade or shrink,
 * so keep only a light parallax and a crisp slide.
 */
fun Modifier.crispSlide(pagerState: PagerState, page: Int): Modifier =
    graphicsLayer {
        val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
        translationX = size.width * offset * 0.12f
    }

private const val PARALLAX = 0.22f

/** Spring used when the user taps a tab: quick (~350 ms) and bounce-free. */
val TabTapSpring: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 380f)

/** Spring used when a swipe is released and the pager snaps to a page. */
val TabSnapSpring: AnimationSpec<Float> = spring(dampingRatio = 0.9f, stiffness = 420f)

/** Fling behaviour with the softer snap spring, for HorizontalPager. */
@Composable
fun rememberTabFlingBehavior(pagerState: PagerState): TargetedFlingBehavior =
    PagerDefaults.flingBehavior(
        state = pagerState,
        snapAnimationSpec = TabSnapSpring
    )

/**
 * Tap navigation that never flashes the pages in between.
 * Far jumps (e.g. tab 0 -> 3) first teleport next to the target,
 * then animate only the last step.
 */
suspend fun PagerState.glideToPage(target: Int) {
    val from = currentPage
    if (abs(target - from) > 1) {
        scrollToPage(if (target > from) target - 1 else target + 1)
    }
    animateScrollToPage(page = target, animationSpec = TabTapSpring)
}
