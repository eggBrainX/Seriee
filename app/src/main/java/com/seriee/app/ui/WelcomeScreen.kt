package com.seriee.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import kotlin.math.abs
import kotlinx.coroutines.launch

private data class WelcomePage(
    @DrawableRes val artRes: Int,
    val titleRes: Int,
    val descRes: Int
)

private val welcomePages = listOf(
    WelcomePage(R.drawable.welcome_illus_1, R.string.welcome_1_title, R.string.welcome_1_desc),
    WelcomePage(R.drawable.welcome_illus_2, R.string.welcome_2_title, R.string.welcome_2_desc),
    WelcomePage(R.drawable.welcome_illus_3, R.string.welcome_3_title, R.string.welcome_3_desc),
    WelcomePage(R.drawable.welcome_illus_4, R.string.welcome_4_title, R.string.welcome_4_desc),
    WelcomePage(R.drawable.welcome_illus_5, R.string.welcome_5_title, R.string.welcome_5_desc),
    WelcomePage(R.drawable.welcome_illus_6, R.string.welcome_6_title, R.string.welcome_6_desc)
)

/**
 * First-run welcome slides. [onFinish] is called when the person taps
 * "Get started" on the last page or skips; the caller persists that so the
 * slides are only shown once.
 *
 * Each slide carries a Material 3 spot illustration. The motion stays on
 * even though the art is static: the card parallaxes against the swipe,
 * floats with a gentle bob and breathes with a slow inner zoom, while
 * the copy fades and rises with the page offset.
 */
@Composable
fun WelcomeScreen(onFinish: () -> Unit) {
    val p = LocalPalette.current
    val pagerState = rememberPagerState { welcomePages.size }
    val scope = rememberCoroutineScope()
    val lastIndex = welcomePages.lastIndex
    val isLast = pagerState.currentPage == lastIndex
    // The fractional pager position is deliberately NOT read here: reading
    // currentPageOffsetFraction in composition recomposed the whole screen
    // on every swipe frame. Each page reads it inside its graphicsLayer
    // blocks (draw phase) instead — see WelcomePageContent.

    // Shared gentle float + breathing zoom for every slide's illustration.
    // Reduce Motion (#183): the illustration rests still and no infinite
    // transition runs at all.
    val reduceMotion = LocalReduceMotion.current
    // Kept as State<Float> (not delegated) so the values are only read in
    // the pages' graphicsLayer blocks, never in composition.
    val animationsActive = LocalAnimationsActive.current
    val (bob, breathe) = if (reduceMotion || !animationsActive) {
        remember { mutableFloatStateOf(0f) } to remember { mutableFloatStateOf(1.06f) }
    } else {
        val floatAnim = rememberInfiniteTransition(label = "welcomeFloat")
        val bobAnim = floatAnim.animateFloat(
            initialValue = -7f,
            targetValue = 7f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "welcomeBob"
        )
        val breatheAnim = floatAnim.animateFloat(
            initialValue = 1.03f,
            targetValue = 1.09f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "welcomeBreathe"
        )
        bobAnim to breatheAnim
    }

    // Back goes to the previous slide; on the first slide it leaves the app as usual.
    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch {
            if (reduceMotion) pagerState.scrollToPage(pagerState.currentPage - 1)
            else pagerState.animateScrollToPage(pagerState.currentPage - 1)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .then(
                if (p.gradient != null && p.gradient.size >= 2 && !p.isNeoBrutalist) {
                    Modifier.background(Brush.verticalGradient(p.gradient))
                } else Modifier
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Cutout-aware (issue #189): clear a taller punch-hole
                // with the status bar hidden, and the side cutout in
                // landscape.
                .padding(
                    top = cutoutAwareTopPadding(),
                    start = displayCutoutStartPadding(),
                    end = displayCutoutEndPadding()
                )
                .navigationBarsPadding()
        ) {
            // Skip (kept in layout on the last page so nothing jumps).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isLast) {
                    Text(
                        stringResource(R.string.welcome_skip),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button, onClick = onFinish)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        color = p.muted
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { index ->
                WelcomePageContent(
                    page = welcomePages[index],
                    index = index,
                    pagerState = pagerState,
                    reduceMotion = reduceMotion,
                    bob = bob,
                    breathe = breathe
                )
            }

            PageDots(
                count = welcomePages.size,
                current = pagerState.currentPage,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 20.dp)
            )

            PrimaryButton(
                text = stringResource(
                    if (isLast) R.string.welcome_start else R.string.welcome_next
                ),
                onClick = {
                    if (isLast) onFinish()
                    else scope.launch {
                        if (reduceMotion) pagerState.scrollToPage(pagerState.currentPage + 1)
                        else pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                },
                gradient = true,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun WelcomePageContent(
    page: WelcomePage,
    index: Int,
    pagerState: PagerState,
    reduceMotion: Boolean,
    bob: State<Float>,
    breathe: State<Float>
) {
    val p = LocalPalette.current
    // Fractional offset from this page, read only inside graphicsLayer
    // blocks below: snapshot reads there invalidate the layer, not the
    // composition, so swiping/bobbing never recomposes the page.
    fun offset(): Float =
        if (reduceMotion) 0f
        else (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
    // Scrollable with a capped illustration height so landscape, short
    // screens and large font scales cannot clip the copy between the
    // Skip row, dots and button (#200). When everything fits, the
    // min-height column still centres it exactly as before.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val illustrationHeight = minOf(maxWidth * 0.75f, maxHeight * 0.42f)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight)
            .padding(horizontal = 32.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val shape = RoundedCornerShape(if (p.isNeoBrutalist) 16.dp else 36.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(illustrationHeight)
                .graphicsLayer {
                    val offset = offset()
                    val clamped = abs(offset).coerceIn(0f, 1f)
                    alpha = 1f - clamped
                    translationX = -offset * 56f
                    translationY = bob.value
                    val scale = 1f - 0.05f * clamped
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .then(
                    if (p.isNeoBrutalist) Modifier.border(3.dp, p.border, shape) else Modifier
                )
        ) {
            Image(
                painter = painterResource(page.artRes),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = breathe.value
                        scaleY = breathe.value
                    },
                contentScale = ContentScale.Crop
            )
        }
        Spacer(Modifier.height(40.dp))
        Column(
            modifier = Modifier.graphicsLayer {
                val offset = offset()
                alpha = 1f - abs(offset).coerceIn(0f, 1f)
                translationY = offset * 90f
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(page.titleRes).let { if (p.isMetro) it.lowercase() else it },
                fontSize = if (p.isMetro) 34.sp else 26.sp,
                lineHeight = if (p.isMetro) 40.sp else 32.sp,
                fontWeight = if (p.isMetro) FontWeight.Light else FontWeight.ExtraBold,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                color = p.text,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(page.descRes),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = p.muted,
                textAlign = TextAlign.Center
            )
        }
    }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val description = stringResource(R.string.welcome_page_of, current + 1, count)
    Row(
        modifier = modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { i ->
            val selected = i == current
            val width by animateDpAsState(
                if (selected) 24.dp else 8.dp,
                animationSpec = motionSpec(tween(300)),
                label = "dotWidth"
            )
            Box(
                modifier = Modifier
                    .size(width = width, height = 8.dp)
                    .clip(CircleShape)
                    .background(if (selected) p.accent else p.muted.copy(alpha = 0.35f))
            )
        }
    }
}
