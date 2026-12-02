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
 *  - Incoming page slides at full speed, outgoing page trails behind (parallax).
 *  - Mid-glide, pages shrink slightly (to 95%) and softly fade (to 55%).
 *  - Settle is a critically-damped spring: no bounce, no overshoot.
 *
 * Every effect is weighted by a bell curve over the page offset —
 * `a * (1 - a)`, which is 0 when the page is settled (offset 0) AND 0
 * when it sits exactly one page away at rest (offset +/-1), peaking
 * mid-glide. The first version weighted effects by the raw offset, so
 * a resting neighbour kept a permanent 22% inward shift at 55% alpha:
 * with the pager keeping +/-1 pages composed, both neighbours piled
 * into the visible area over the current page ("numpuk"). At rest the
 * transform must be exactly zero — that is what the bell curve buys.
 *
 * Runs entirely inside graphicsLayer (draw phase): no recomposition,
 * no offscreen layers.
 */
fun Modifier.depthGlide(pagerState: PagerState, page: Int): Modifier =
    graphicsLayer {
        // 0 = settled page, -1 / +1 = right / left neighbour at rest.
        val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
        val a = abs(offset).coerceIn(0f, 1f)
        // 0 at rest (offset 0 and +/-1), 1 mid-glide (offset +/-0.5).
        val bell = a * (1f - a) * 4f

        // The pager already moves the page by -offset * width;
        // adding back a fraction of it makes the page move slower (parallax).
        translationX = size.width * offset * PARALLAX * (1f - a)

        val s = 1f - bell * 0.05f
        scaleX = s
        scaleY = s
        alpha = 1f - bell * 0.45f
    }

/**
 * Neo-brutalist variant: hard-edged themes should not fade or shrink,
 * so keep only a light parallax and a crisp slide. Same bell-curve rule
 * as [depthGlide]: zero shift when settled or resting one page away.
 */
fun Modifier.crispSlide(pagerState: PagerState, page: Int): Modifier =
    graphicsLayer {
        val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
        val a = abs(offset).coerceIn(0f, 1f)
        translationX = size.width * offset * 0.12f * (1f - a)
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
