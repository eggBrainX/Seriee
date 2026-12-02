package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private val MascotBody = Color(0xFF26282F)
private val MascotLeaf = Color(0xFF79A84E)
private val MascotBackdrop = Color(0xFFF3D9AE)
private val CatGrey = Color(0xFF8E939B)
private val CatGreyDark = Color(0xFF6E737C)
private val CatBelly = Color(0xFFC3C8CF)
private val BucketDark = Color(0xFF22262B)
private val PopcornCream = Color(0xFFF7E9C8)
private val PopcornShade = Color(0xFFEBD6A4)
private val MouthDark = Color(0xFF40343C)
private val TonguePink = Color(0xFFF1918A)

/** Diagonal white stripes on a transparent (dark) band, Vetro-mascot style. */
@Composable
private fun StripeBand(modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds()) {
        Row(Modifier.fillMaxSize().offset(x = (-8).dp)) {
            repeat(6) {
                Box(
                    Modifier
                        .width(13.dp)
                        .fillMaxHeight()
                        .graphicsLayer { rotationZ = 24f }
                        .background(Color.White)
                )
                Spacer(Modifier.width(13.dp))
            }
        }
    }
}

/** One big excited cat eye; [blink] scales it shut from the centre. */
@Composable
private fun CatEye(blink: Float) {
    Box(
        Modifier
            .size(27.dp)
            .graphicsLayer {
                scaleY = blink
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .clip(CircleShape)
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(13.dp)
                .clip(CircleShape)
                .background(MascotBody)
        ) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/**
 * Mungkis, Seriee's mascot — a cat sitting in a popcorn bucket, drawn
 * entirely in Compose so it can move: it holds Mungkis' clapperboard
 * (the clapper still snaps), the eyes blink, the tail sways behind the
 * bucket and the whole body breathes with a soft bounce.
 */
@Composable
fun SerieeMascot(modifier: Modifier = Modifier) {
    val clap = remember { Animatable(-17f) }
    val blink = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(2600)
            clap.animateTo(0f, tween(110, easing = EaseIn))
            delay(120)
            clap.animateTo(-17f, spring(dampingRatio = 0.42f, stiffness = 320f))
        }
    }
    LaunchedEffect(Unit) {
        var cycle = 0
        while (true) {
            delay(2500L + (cycle % 3) * 350L)
            blink.animateTo(0.08f, tween(70))
            blink.animateTo(1f, tween(130))
            cycle++
        }
    }

    val infinite = rememberInfiniteTransition(label = "mascot")
    val bounce by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Reverse),
        label = "bounce"
    )
    val armWave by infinite.animateFloat(
        initialValue = -4f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "armWave"
    )
    val tailSway by infinite.animateFloat(
        initialValue = -5f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(tween(1300), RepeatMode.Reverse),
        label = "tailSway"
    )

    Box(
        modifier
            .size(190.dp, 196.dp)
            .graphicsLayer { translationY = bounce }
    ) {
        // Soft peach disc behind the character (also keeps it readable on dark themes).
        Box(
            Modifier
                .align(Alignment.Center)
                .offset(y = 8.dp)
                .size(168.dp)
                .clip(CircleShape)
                .background(MascotBackdrop.copy(alpha = 0.5f))
        )

        // Tail, peeking out behind the bucket on the right and swaying.
        Canvas(
            Modifier
                .align(Alignment.CenterEnd)
                .offset(x = 2.dp, y = 40.dp)
                .size(56.dp, 66.dp)
                .graphicsLayer {
                    rotationZ = tailSway
                    transformOrigin = TransformOrigin(0.1f, 0.95f)
                }
        ) {
            val path = Path().apply {
                moveTo(size.width * 0.12f, size.height * 0.96f)
                quadraticBezierTo(
                    size.width * 0.95f, size.height * 0.88f,
                    size.width * 0.88f, size.height * 0.18f
                )
            }
            drawPath(
                path,
                color = CatGrey,
                style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Popcorn bucket: trapezoid with green stripes, popcorn spilling
        // over the top edge. The cat sits inside it.
        Canvas(
            Modifier
                .align(Alignment.BottomCenter)
                .size(172.dp, 98.dp)
        ) {
            val w = size.width
            val h = size.height
            val topY = 16.dp.toPx()
            val bucket = Path().apply {
                moveTo(6.dp.toPx(), topY)
                lineTo(w - 6.dp.toPx(), topY)
                lineTo(w - 26.dp.toPx(), h)
                lineTo(26.dp.toPx(), h)
                close()
            }
            // Popcorn first, so the bucket covers the kernels' bottoms.
            val kernels = listOf(18f, 42f, 66f, 88f, 110f, 132f, 152f)
            kernels.forEachIndexed { i, xDp ->
                val r = if (i % 2 == 0) 13.dp.toPx() else 11.dp.toPx()
                val cx = xDp.dp.toPx()
                val cy = topY - 2.dp.toPx() + (if (i % 2 == 0) 0f else 3.dp.toPx())
                drawCircle(PopcornCream, radius = r, center = Offset(cx, cy))
                drawCircle(
                    PopcornShade.copy(alpha = 0.7f),
                    radius = r * 0.45f,
                    center = Offset(cx + r * 0.3f, cy + r * 0.35f)
                )
            }
            drawPath(bucket, BucketDark)
            clipPath(bucket) {
                var x = 2.dp.toPx()
                val stripeW = 17.dp.toPx()
                val step = 34.dp.toPx()
                while (x < w) {
                    drawRect(
                        color = MascotLeaf,
                        topLeft = Offset(x, 0f),
                        size = Size(stripeW, h)
                    )
                    x += step
                }
            }
            drawPath(bucket, Color.Black.copy(alpha = 0.22f), style = Stroke(width = 2.dp.toPx()))
        }

        // Chest patch, mostly tucked behind the bucket rim.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = 96.dp)
                .size(62.dp, 30.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(CatBelly)
        )

        // Ears, behind the head circle.
        Canvas(
            Modifier
                .align(Alignment.TopCenter)
                .size(190.dp, 118.dp)
        ) {
            fun ear(pts: List<Offset>, innerScale: Float) {
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    close()
                }
                drawPath(path, CatGrey)
                val cx = (pts[0].x + pts[1].x + pts[2].x) / 3f
                val cy = (pts[0].y + pts[1].y + pts[2].y) / 3f
                val inner = Path().apply {
                    val p = pts.map {
                        Offset(cx + (it.x - cx) * innerScale, cy + (it.y - cy) * innerScale)
                    }
                    moveTo(p[0].x, p[0].y)
                    lineTo(p[1].x, p[1].y)
                    lineTo(p[2].x, p[2].y)
                    close()
                }
                drawPath(inner, CatGreyDark)
            }
            ear(
                listOf(
                    Offset(50.dp.toPx(), 36.dp.toPx()),
                    Offset(63.dp.toPx(), 3.dp.toPx()),
                    Offset(85.dp.toPx(), 28.dp.toPx())
                ),
                0.55f
            )
            ear(
                listOf(
                    Offset(105.dp.toPx(), 28.dp.toPx()),
                    Offset(127.dp.toPx(), 3.dp.toPx()),
                    Offset(140.dp.toPx(), 36.dp.toPx())
                ),
                0.55f
            )
        }

        // Head.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = 18.dp)
                .size(96.dp)
                .clip(CircleShape)
                .background(CatGrey)
        ) {
            // Muzzle patch.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (-4).dp)
                    .size(48.dp, 30.dp)
                    .clip(CircleShape)
                    .background(CatBelly.copy(alpha = 0.85f))
            )
            // Eyes.
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = 26.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Row {
                    CatEye(blink.value)
                    Spacer(Modifier.width(18.dp))
                    CatEye(blink.value)
                }
            }
            // Nose.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 56.dp)
                    .size(11.dp, 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MouthDark)
            )
            // Open happy mouth with a tongue.
            Canvas(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 62.dp)
                    .size(30.dp, 16.dp)
            ) {
                val mouth = Path().apply {
                    moveTo(2.dp.toPx(), 1.dp.toPx())
                    lineTo(28.dp.toPx(), 1.dp.toPx())
                    quadraticBezierTo(
                        size.width / 2f, size.height * 1.15f,
                        2.dp.toPx(), 1.dp.toPx()
                    )
                    close()
                }
                drawPath(mouth, MouthDark)
                drawArc(
                    color = TonguePink,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(9.dp.toPx(), 7.dp.toPx()),
                    size = Size(12.dp.toPx(), 9.dp.toPx())
                )
            }
        }

        // Raised arm holding the clapperboard, waving gently from the
        // shoulder. The clapper still snaps, like the old Mungkis.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .offset(x = 2.dp, y = 24.dp)
                .size(58.dp, 80.dp)
                .graphicsLayer {
                    rotationZ = armWave
                    transformOrigin = TransformOrigin(0.85f, 0.95f)
                }
        ) {
            // Arm.
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-4).dp, y = (-6).dp)
                    .size(15.dp, 46.dp)
                    .graphicsLayer { rotationZ = 18f }
                    .clip(RoundedCornerShape(8.dp))
                    .background(CatGrey)
            )
            // Clapperboard.
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .size(46.dp, 38.dp)
            ) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .size(34.dp, 24.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MascotBody)
                ) {
                    Box(
                        Modifier
                            .offset(x = 5.dp, y = 7.dp)
                            .size(16.dp, 2.dp)
                            .background(Color.White.copy(alpha = 0.45f))
                    )
                    Box(
                        Modifier
                            .offset(x = 5.dp, y = 13.dp)
                            .size(11.dp, 2.dp)
                            .background(Color.White.copy(alpha = 0.45f))
                    )
                }
                // Hinged clapper bar.
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .size(34.dp, 10.dp)
                        .graphicsLayer {
                            rotationZ = clap.value
                            transformOrigin = TransformOrigin(0.05f, 1f)
                        }
                        .clip(RoundedCornerShape(3.dp))
                        .background(MascotBody)
                ) {
                    StripeBand(Modifier.fillMaxSize())
                }
                // Paw gripping the board's corner.
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = 26.dp, y = 2.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(CatGrey)
                )
            }
        }

        // Resting paw draped over the bucket rim.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(x = 47.dp, y = 100.dp)
                .size(32.dp, 17.dp)
                .graphicsLayer { rotationZ = -8f }
                .clip(RoundedCornerShape(9.dp))
                .background(CatGrey)
        ) {
            Box(
                Modifier
                    .offset(x = 11.dp, y = 4.dp)
                    .size(1.6.dp, 9.dp)
                    .background(CatGreyDark)
            )
            Box(
                Modifier
                    .offset(x = 19.dp, y = 4.dp)
                    .size(1.6.dp, 9.dp)
                    .background(CatGreyDark)
            )
        }
    }
}
