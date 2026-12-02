package com.seriee.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private val MascotLeaf = Color(0xFF79A84E)
private val MascotLeafLight = Color(0xFF93BC60)
private val MascotBackdrop = Color(0xFFF3D9AE)
private val CatOrange = Color(0xFFF39C3D)
private val CatOrangeDark = Color(0xFFE8892B)
private val CatBelly = Color(0xFFFBD9A8)
private val CatBlush = Color(0xFFF6A08C)
private val FilmAmber = Color(0xFFE8912D)
private val FilmDark = Color(0xFFB25F1E)

/**
 * Mungkis, Seriee's mascot — a chubby orange cat with a leaf sprout,
 * drawn entirely in Compose so it can move: it breathes slowly, the
 * leaf sways, the tail tip stirs and the whole body bobs softly.
 * A roll of film rests by its foot.
 */
@Composable
fun SerieeMascot(modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "mascot")
    val bounce by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -3f,
        animationSpec = infiniteRepeatable(tween(1700), RepeatMode.Reverse),
        label = "bounce"
    )
    val breathe by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.025f,
        animationSpec = infiniteRepeatable(tween(1900), RepeatMode.Reverse),
        label = "breathe"
    )
    val leafSway by infinite.animateFloat(
        initialValue = -6f,
        targetValue = 7f,
        animationSpec = infiniteRepeatable(tween(1150), RepeatMode.Reverse),
        label = "leafSway"
    )
    val tailSway by infinite.animateFloat(
        initialValue = -3f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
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

        // Tail, curled around the body's left side along the ground.
        Canvas(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = 2.dp, y = (-4).dp)
                .size(96.dp, 44.dp)
                .graphicsLayer {
                    rotationZ = tailSway
                    transformOrigin = TransformOrigin(0.95f, 0.6f)
                }
        ) {
            val path = Path().apply {
                moveTo(size.width * 0.97f, size.height * 0.25f)
                quadraticBezierTo(
                    size.width * 0.45f, size.height * 1.05f,
                    size.width * 0.06f, size.height * 0.55f
                )
            }
            drawPath(
                path,
                color = CatOrangeDark,
                style = Stroke(width = 13.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Film roll by the right foot, with a loose strip curling away.
        Canvas(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-6).dp, y = (-2).dp)
                .size(56.dp, 48.dp)
        ) {
            // Loose strip on the ground.
            val strip = Path().apply {
                moveTo(size.width * 0.55f, size.height * 0.92f)
                quadraticBezierTo(
                    size.width * 0.2f, size.height * 1.02f,
                    size.width * 0.04f, size.height * 0.78f
                )
            }
            drawPath(
                strip,
                color = FilmAmber,
                style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            )
            // Roll body.
            drawRoundRect(
                color = FilmAmber,
                topLeft = Offset(size.width * 0.38f, size.height * 0.16f),
                size = Size(size.width * 0.52f, size.height * 0.8f),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
            // Roll top.
            drawOval(
                color = CatBelly,
                topLeft = Offset(size.width * 0.38f, size.height * 0.06f),
                size = Size(size.width * 0.52f, size.height * 0.2f)
            )
            // Sprocket holes down both edges of the roll.
            val holeW = 3.5.dp.toPx()
            val holeH = 5.dp.toPx()
            var hy = size.height * 0.3f
            while (hy < size.height * 0.85f) {
                drawRect(
                    color = FilmDark,
                    topLeft = Offset(size.width * 0.44f, hy),
                    size = Size(holeW, holeH)
                )
                drawRect(
                    color = FilmDark,
                    topLeft = Offset(size.width * 0.79f, hy),
                    size = Size(holeW, holeH)
                )
                hy += size.height * 0.18f
            }
        }

        // Body group (breathes): ears, body, face, paws, feet.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .size(150.dp, 168.dp)
                .graphicsLayer {
                    scaleX = breathe
                    scaleY = breathe
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
        ) {
            // Ears.
            Canvas(Modifier.fillMaxSize()) {
                fun ear(pts: List<Offset>) {
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        close()
                    }
                    drawPath(path, CatOrange)
                    val cx = (pts[0].x + pts[1].x + pts[2].x) / 3f
                    val cy = (pts[0].y + pts[1].y + pts[2].y) / 3f
                    val inner = Path().apply {
                        val p = pts.map {
                            Offset(cx + (it.x - cx) * 0.52f, cy + (it.y - cy) * 0.52f)
                        }
                        moveTo(p[0].x, p[0].y)
                        lineTo(p[1].x, p[1].y)
                        lineTo(p[2].x, p[2].y)
                        close()
                    }
                    drawPath(inner, CatOrangeDark)
                }
                ear(
                    listOf(
                        Offset(28.dp.toPx(), 34.dp.toPx()),
                        Offset(38.dp.toPx(), 4.dp.toPx()),
                        Offset(60.dp.toPx(), 26.dp.toPx())
                    )
                )
                ear(
                    listOf(
                        Offset(90.dp.toPx(), 26.dp.toPx()),
                        Offset(112.dp.toPx(), 4.dp.toPx()),
                        Offset(122.dp.toPx(), 34.dp.toPx())
                    )
                )
            }

            // Chubby body.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .size(132.dp, 140.dp)
                    .clip(RoundedCornerShape(percent = 46))
                    .background(CatOrange)
            ) {
                // Belly patch.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = 10.dp)
                        .size(86.dp, 74.dp)
                        .clip(CircleShape)
                        .background(CatBelly.copy(alpha = 0.9f))
                )
            }

            // Leaf sprout, swaying from its stem at the top of the head.
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 34.dp, y = (-2).dp)
                    .size(46.dp, 26.dp)
                    .graphicsLayer {
                        rotationZ = leafSway
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
            ) {
                Box(
                    Modifier
                        .offset(x = 2.dp, y = 4.dp)
                        .size(28.dp, 16.dp)
                        .graphicsLayer { rotationZ = -16f }
                        .clip(RoundedCornerShape(topStartPercent = 100, bottomEndPercent = 100))
                        .background(MascotLeaf)
                )
                Box(
                    Modifier
                        .offset(x = 20.dp, y = 0.dp)
                        .size(22.dp, 14.dp)
                        .graphicsLayer { rotationZ = 24f }
                        .clip(RoundedCornerShape(topStartPercent = 100, bottomEndPercent = 100))
                        .background(MascotLeafLight)
                )
            }

            // Face: closed happy eyes, a small w mouth, blush cheeks.
            Canvas(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 44.dp)
                    .size(120.dp, 44.dp)
            ) {
                val stroke = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                // Happy closed eyes (upward arcs).
                drawArc(
                    color = Color(0xFF4A3220),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(18.dp.toPx(), 4.dp.toPx()),
                    size = Size(22.dp.toPx(), 13.dp.toPx()),
                    style = stroke
                )
                drawArc(
                    color = Color(0xFF4A3220),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(80.dp.toPx(), 4.dp.toPx()),
                    size = Size(22.dp.toPx(), 13.dp.toPx()),
                    style = stroke
                )
                // W mouth (two small downward arcs).
                drawArc(
                    color = Color(0xFF4A3220),
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(51.dp.toPx(), 20.dp.toPx()),
                    size = Size(9.dp.toPx(), 6.dp.toPx()),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color(0xFF4A3220),
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(60.dp.toPx(), 20.dp.toPx()),
                    size = Size(9.dp.toPx(), 6.dp.toPx()),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            // Blush.
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 22.dp, y = 62.dp)
                    .size(16.dp, 9.dp)
                    .clip(CircleShape)
                    .background(CatBlush.copy(alpha = 0.55f))
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-22).dp, y = 62.dp)
                    .size(16.dp, 9.dp)
                    .clip(CircleShape)
                    .background(CatBlush.copy(alpha = 0.55f))
            )

            // Front paws resting on the belly.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = 24.dp, y = (-34).dp)
                    .size(15.dp, 26.dp)
                    .graphicsLayer { rotationZ = 14f }
                    .clip(RoundedCornerShape(8.dp))
                    .background(CatOrangeDark)
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-24).dp, y = (-34).dp)
                    .size(15.dp, 26.dp)
                    .graphicsLayer { rotationZ = -14f }
                    .clip(RoundedCornerShape(8.dp))
                    .background(CatOrangeDark)
            )

            // Feet with toe beans.
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (-2).dp)
            ) {
                Foot()
                Spacer(Modifier.width(30.dp))
                Foot()
            }
        }
    }
}

/** One front foot: an orange oval with a cream paw pad and toe dots. */
@Composable
private fun Foot() {
    Box(
        Modifier
            .size(31.dp, 17.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(CatOrange),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .offset(y = 2.dp)
                .size(11.dp, 8.dp)
                .clip(CircleShape)
                .background(CatBelly)
        )
        Row(Modifier.offset(y = (-4).dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .size(3.5.dp)
                        .clip(CircleShape)
                        .background(CatBelly)
                )
                if (it < 2) Spacer(Modifier.width(3.dp))
            }
        }
    }
}
