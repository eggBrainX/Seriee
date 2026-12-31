package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.seriee.app.R
import com.seriee.app.data.FabStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Idle delight animations park in battery saver too (a11y L9). */
@Composable
private fun fabAnimationsActive(): Boolean {
    val context = LocalContext.current
    val powerSave = remember(context) {
        (context.getSystemService(android.content.Context.POWER_SERVICE)
            as? android.os.PowerManager)?.isPowerSaveMode == true
    }
    return LocalAnimationsActive.current && !powerSave
}

/** A replacement animation cancels this step, not the long-lived idle loop. */
internal suspend fun continueAfterAnimationCancellation(block: suspend () -> Unit) {
    try {
        block()
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
}

/**
 * The add (+) button of the bottom bar, in the style the user picked
 * in Look & Feel ([FabStyle]). Cat is the maintainer's own animated
 * artwork (CatPlusButton.kt); Classic is the themed orb the app
 * shipped before; the rest are small Canvas buttons drawn for this
 * picker, each with its own tap animation.
 */
@Composable
fun SerieeAddButton(
    style: FabStyle,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    // Non-Classic artwork keeps its colours, but in Metro/Neo/Cyber
    // it sits on a themed tile so the centre button's SHAPE follows
    // the theme instead of staying a round disc (hunt9 M15).
    val themedTile = style != FabStyle.Classic &&
        (p.isMetro || p.isNeoBrutalist || p.isCyber)
    if (themedTile) {
        Box(
            modifier = modifier
                .themedSurface(RoundedCornerShape(18.dp), p.primary)
                .padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            SerieeAddButtonArtwork(style, Modifier.fillMaxSize(), onClick)
        }
    } else {
        SerieeAddButtonArtwork(style, modifier, onClick)
    }
}

@Composable
private fun SerieeAddButtonArtwork(
    style: FabStyle,
    modifier: Modifier,
    onClick: () -> Unit
) {
    when (style) {
        FabStyle.Cat -> CatPlusButton(modifier = modifier, onClick = onClick)
        FabStyle.Classic -> LiquidAddOrb(modifier = modifier, onClick = onClick)
        FabStyle.Clapper -> ClapperFab(modifier = modifier, onClick = onClick)
        FabStyle.Spin -> SpinPlusFab(modifier = modifier, onClick = onClick)
        FabStyle.Neon -> NeonFab(modifier = modifier, onClick = onClick)
        FabStyle.Coin -> CoinFab(modifier = modifier, onClick = onClick)
    }
}

private fun DrawScope.drawPlus(center: Offset, arm: Float, width: Float, color: Color) {
    drawRoundRect(
        color,
        Offset(center.x - width / 2, center.y - arm / 2),
        Size(width, arm),
        CornerRadius(width / 2, width / 2)
    )
    drawRoundRect(
        color,
        Offset(center.x - arm / 2, center.y - width / 2),
        Size(arm, width),
        CornerRadius(width / 2, width / 2)
    )
}

/** Dark badge with an amber ring; the plus spins a quarter turn per tap. */
@Composable
private fun SpinPlusFab(modifier: Modifier, onClick: () -> Unit) {
    val addLabel = stringResource(R.string.nav_add_desc)
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(0f) }
    val spinOnce: suspend () -> Unit = {
        rotation.animateTo(
            rotation.value + 90f,
            spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)
        )
    }
    val animationsActive = fabAnimationsActive()
    LaunchedEffect(reduceMotion, animationsActive) {
        if (reduceMotion || !animationsActive) {
            rotation.snapTo(0f)
        } else {
            while (true) {
                delay(3400)
                continueAfterAnimationCancellation { spinOnce() }
            }
        }
    }
    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .semantics(mergeDescendants = true) { contentDescription = addLabel }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button
            ) {
                if (!reduceMotion) scope.launch { spinOnce() }
                onClick()
            }
    ) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            val c = Offset(200f, 200f)
            drawCircle(Color(0xFF2B2B30), 190f, c)
            drawCircle(Color(0xFFF2AE45), 170f, c, style = Stroke(7f))
            rotate(rotation.value, pivot = c) {
                drawPlus(c, 152f, 40f, Color(0xFFF2AE45))
            }
        }
    }
}

/** Black badge with a neon plus whose glow breathes while idle. */
@Composable
private fun NeonFab(modifier: Modifier, onClick: () -> Unit) {
    val addLabel = stringResource(R.string.nav_add_desc)
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val flash = remember { Animatable(0f) }
    val animationsActive = fabAnimationsActive()
    val t = rememberInfiniteTransition(label = "neonGlow")
    val glowState = if (reduceMotion || !animationsActive) {
        remember { mutableStateOf(1f) }
    } else {
        t.animateFloat(
            0.72f, 1f,
            infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "glow"
        )
    }
    val glow by glowState
    LaunchedEffect(reduceMotion, animationsActive) {
        if (reduceMotion) flash.snapTo(0f)
    }
    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .semantics(mergeDescendants = true) { contentDescription = addLabel }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button
            ) {
                if (!reduceMotion) scope.launch {
                    flash.snapTo(1f)
                    flash.animateTo(0f, tween(450))
                }
                onClick()
            }
    ) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            val c = Offset(200f, 200f)
            val boost = flash.value
            drawCircle(Color(0xFF0A0A10), 190f, c)
            drawCircle(
                Color(0xFF00E5FF), 178f, c,
                style = Stroke(30f), alpha = 0.08f + 0.10f * glow + 0.25f * boost
            )
            drawCircle(
                Color(0xFF00E5FF), 172f, c,
                style = Stroke(6f), alpha = (0.35f + 0.65f * glow + boost).coerceAtMost(1f)
            )
            drawPlus(c, 170f, 62f, Color(0xFFFF2E88).copy(alpha = (0.35f * glow + 0.55f * boost).coerceAtMost(1f)))
            drawPlus(c, 170f, 46f, Color(0xFF00E5FF).copy(alpha = (0.65f * glow + boost).coerceAtMost(1f)))
            drawPlus(c, 170f, 25f + 7f * glow + 9f * boost, Color(0xFFE8FFFF))
        }
    }
}

/** Gold coin with an embossed plus; flips once per tap. */
@Composable
private fun CoinFab(modifier: Modifier, onClick: () -> Unit) {
    val addLabel = stringResource(R.string.nav_add_desc)
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val flip = remember { Animatable(0f) }
    val flipOnce: suspend () -> Unit = {
        flip.snapTo(0f)
        flip.animateTo(360f, tween(550, easing = FastOutSlowInEasing))
    }
    val animationsActive = fabAnimationsActive()
    LaunchedEffect(reduceMotion, animationsActive) {
        if (reduceMotion || !animationsActive) {
            flip.snapTo(0f)
        } else {
            while (true) {
                delay(5200)
                continueAfterAnimationCancellation { flipOnce() }
            }
        }
    }
    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer {
                rotationY = flip.value
                cameraDistance = 14f * density
            }
            .semantics(mergeDescendants = true) { contentDescription = addLabel }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button
            ) {
                if (!reduceMotion) scope.launch { flipOnce() }
                onClick()
            }
    ) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            val c = Offset(200f, 200f)
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFFFFD65A), Color(0xFFE8A91F)),
                    center = c, radius = 190f
                ),
                190f, c
            )
            drawCircle(Color(0xFFB07C1A), 164f, c, style = Stroke(8f))
            drawPlus(Offset(205f, 206f), 148f, 46f, Color(0xFFB07C1A))
            drawPlus(c, 148f, 46f, Color(0xFFFFF0BE))
        }
    }
}

/** The app's clapperboard mark on a cream badge; the clapper snaps shut per tap. */
@Composable
private fun ClapperFab(modifier: Modifier, onClick: () -> Unit) {
    val addLabel = stringResource(R.string.nav_add_desc)
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val clap = remember { Animatable(-26f) }
    val snapOnce: suspend () -> Unit = {
        clap.animateTo(0f, tween(90))
        clap.animateTo(
            -26f,
            spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
        )
    }
    val animationsActive = fabAnimationsActive()
    LaunchedEffect(reduceMotion, animationsActive) {
        if (reduceMotion || !animationsActive) {
            clap.snapTo(-26f)
        } else {
            while (true) {
                delay(4300)
                continueAfterAnimationCancellation { snapOnce() }
            }
        }
    }
    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .semantics(mergeDescendants = true) { contentDescription = addLabel }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button
            ) {
                if (!reduceMotion) scope.launch { snapOnce() }
                onClick()
            }
    ) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            val c = Offset(200f, 200f)
            drawCircle(Color(0xFFFDF8EF), 190f, c)
            drawCircle(Color(0xFF40251A), 184f, c, style = Stroke(7f))
            rotate(8f, pivot = c) {
                drawRoundRect(
                    Color(0xFF26222A),
                    Offset(84f, 148f), Size(232f, 122f),
                    CornerRadius(10f, 10f)
                )
                rotate(clap.value, pivot = Offset(84f, 148f)) {
                    val bar = Path().apply {
                        addRoundRect(RoundRect(84f, 114f, 316f, 148f, CornerRadius(8f, 8f)))
                    }
                    clipPath(bar) {
                        drawRect(Color(0xFF26222A), Offset(84f, 114f), Size(232f, 34f))
                        for (i in 0 until 5) {
                            if (i % 2 == 0) {
                                val x = 94f + i * 44f
                                val stripe = Path().apply {
                                    moveTo(x, 148f)
                                    lineTo(x + 22f, 148f)
                                    lineTo(x + 34f, 114f)
                                    lineTo(x + 12f, 114f)
                                    close()
                                }
                                drawPath(stripe, Color(0xFFF5F5F5))
                            }
                        }
                    }
                }
                drawPlus(Offset(200f, 209f), 84f, 26f, Color.White)
            }
        }
    }
}

@Composable
private fun LiquidAddOrb(
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val addLabel = stringResource(R.string.nav_add_desc)
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = modifier.semantics(mergeDescendants = true) {
                contentDescription = addLabel
            },
            onClick = onClick,
            role = Role.Button,
            backgroundColor = NeoBrutalistColors.Yellow,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = null,
                tint = NeoBrutalistColors.Black,
                modifier = Modifier.size(28.dp)
            )
        }
        return
    }
    if (p.isMetro) {
        // A solid accent tile that tips away from the finger.
        val metroInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .metroTilt(metroInteraction)
                .background(p.accent)
                .semantics(mergeDescendants = true) { contentDescription = addLabel }
                .clickable(
                    interactionSource = metroInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = null,
                tint = p.onAccent,
                modifier = Modifier.size(28.dp)
            )
        }
        return
    }
    if (p.isCyber) {
        // Chamfered neon slab (hunt5): Cyber used to fall through to the
        // round liquid-glass orb, unlike every other Cyber surface.
        // RoundedCornerShape resolves to the Cyber chamfer in this package.
        val cyberShape = RoundedCornerShape(18.dp)
        Box(
            modifier = modifier
                .themedSurface(cyberShape, p.primary)
                .semantics(mergeDescendants = true) { contentDescription = addLabel }
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = null,
                tint = p.onPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = motionSpec(
            spring(
                dampingRatio = 0.72f,
                stiffness = 460f
            )
        ),
        label = "fabScale"
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(16.dp, CircleShape)
            .liquidGlass(
                shape = CircleShape,
                tint = p.primary.copy(alpha = if (p.isGlass) 0.92f else 1f),
                blurRadius = 20.dp,
                refractionHeight = 16.dp,
                refractionAmount = 32.dp,
                chromaticAberration = true,
                elevated = true,
                withHighlight = true,
                withBorder = true,
                lens = true
            )
            .background(
                Brush.linearGradient(
                    listOf(
                        p.primaryGradientFill.copy(alpha = if (p.isGlass) 0.6f else 1f),
                        p.accentGradientFill.copy(alpha = if (p.isGlass) 0.6f else 1f)
                    )
                ),
                CircleShape
            )
            .border(2.dp, p.bg.copy(alpha = 0.85f), CircleShape)
            .semantics(mergeDescendants = true) { contentDescription = addLabel }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = null,
            tint = p.onPrimaryAccent,
            modifier = Modifier.size(26.dp)
        )
    }
}

