package com.seriee.app.ui

import android.graphics.Paint as NativePaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

// ---------- Colors ----------
private val Orange = Color(0xFFE8913F)
private val OrangeDark = Color(0xFFC8702A)
private val Cream = Color(0xFFFFF1DE)
private val Pink = Color(0xFFF4A6A0)
private val Outline = Color(0xFF9A4F23)
private val Whisker = Color(0xFFB88A5E)
private val Blue = Color(0xFF3B9BD6)
private val BlueTag = Color(0xFF4FB3E8)
private val Bow = Color(0xFF6B4A3A)
private val EyeOuter = Color(0xFF6B3F24)
private val EyeInner = Color(0xFF2A150C)
private val CapColor = Color(0xFF2B2B33)
private val CapBrim = Color(0xFF1D1D23)
private val ReelRing = Color(0xFF5C5F66)
private val ReelDark = Color(0xFF1E1E22)
private val Spoke = Color(0xFF6E7178)
private val Hub = Color(0xFF8A8D94)
private val Gold = Color(0xFFF2C75B)


// ---------- Seriee entry point ----------
/**
 * Mungkis, Seriee's mascot — the owner's cat design: an orange cat in a
 * cap holding a spinning film reel. It blinks, breathes, tilts its head,
 * twitches an ear and sways its tail.
 */
@Composable
fun SerieeMascot(modifier: Modifier = Modifier) {
    AnimatedCatMascot(modifier.width(176.dp))
}

// ---------- Public composable ----------
@Composable
fun AnimatedCatMascot(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "cat")

    val tail by t.animateFloat(
        initialValue = -14f, targetValue = 16f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "tail"
    )
    val breath by t.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath"
    )
    val tilt by t.animateFloat(
        initialValue = -3f, targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "tilt"
    )
    val reelAngle by t.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(6000, easing = LinearEasing)),
        label = "reel"
    )
    // Kedip tiap 4 detik
    val blink by t.animateFloat(
        initialValue = 1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 4000
                1f at 0
                1f at 3700
                0.05f at 3800
                1f at 3900
            }
        ),
        label = "blink"
    )
    // Telinga kanan berkedut tiap 3.5 detik
    val ear by t.animateFloat(
        initialValue = 0f, targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 3500
                0f at 0
                0f at 2800
                -10f at 2900
                4f at 3000
                0f at 3100
            }
        ),
        label = "ear"
    )

    val assets = remember {
        CatAssets(
            label = NativePaint().apply {
                isAntiAlias = true
                color = Gold.toArgb()
                typeface = Typeface.DEFAULT_BOLD
                textSize = 12f
                textAlign = NativePaint.Align.CENTER
                letterSpacing = 0.08f
            },
            badge = NativePaint().apply {
                isAntiAlias = true
                color = CapColor.toArgb()
                typeface = Typeface.DEFAULT_BOLD
                textSize = 20f
                textAlign = NativePaint.Align.CENTER
            },
            topArc = AndroidPath().apply { addArc(RectF(158f, 353f, 242f, 437f), 205f, 130f) },
            bottomArc = AndroidPath().apply { addArc(RectF(148f, 343f, 252f, 447f), 150f, -120f) }
        )
    }

    Canvas(modifier = modifier.aspectRatio(400f / 600f)) {
        val s = size.width / 400f
        scale(s, s, pivot = Offset.Zero) {
            rotate(tail, pivot = Offset(270f, 480f)) { drawTail() }
            scale(1f, 1f + 0.012f * breath, pivot = Offset(200f, 550f)) {
                drawBody(reelAngle, assets)
            }
            rotate(tilt, pivot = Offset(200f, 280f)) { drawHead(blink, ear, assets) }
        }
    }
}

private class CatAssets(
    val label: NativePaint,
    val badge: NativePaint,
    val topArc: AndroidPath,
    val bottomArc: AndroidPath
)

// ---------- Helpers ----------
private fun DrawScope.ovalC(cx: Float, cy: Float, rx: Float, ry: Float, color: Color, outline: Boolean = true) {
    val tl = Offset(cx - rx, cy - ry)
    val sz = Size(rx * 2, ry * 2)
    drawOval(color, tl, sz)
    if (outline) drawOval(Outline, tl, sz, style = Stroke(width = 3f))
}

private fun DrawScope.filledPath(p: Path, color: Color, outline: Boolean = true) {
    drawPath(p, color)
    if (outline) drawPath(p, Outline, style = Stroke(width = 3f, join = StrokeJoin.Round))
}

// ---------- Parts ----------
private fun DrawScope.drawTail() {
    val p = Path().apply {
        moveTo(270f, 480f)
        cubicTo(340f, 490f, 360f, 440f, 345f, 390f)
        cubicTo(335f, 350f, 360f, 320f, 395f, 330f)
        cubicTo(420f, 345f, 405f, 380f, 395f, 410f)
        cubicTo(385f, 480f, 340f, 540f, 275f, 525f)
        close()
    }
    drawPath(p, Orange)
    clipPath(p) { drawOval(Cream, Offset(355f, 322f), Size(60f, 62f)) }
    drawPath(p, Outline, style = Stroke(width = 3f, join = StrokeJoin.Round))
}

private fun DrawScope.drawBody(reelAngle: Float, a: CatAssets) {
    // badan
    ovalC(200f, 415f, 75f, 135f, Orange)
    ovalC(200f, 470f, 50f, 75f, Cream, outline = false)
    ovalC(168f, 565f, 34f, 22f, Cream)
    ovalC(232f, 565f, 34f, 22f, Cream)

    // lengan
    val arms = listOf(
        Offset(135f, 325f) to Offset(110f, 400f),
        Offset(265f, 325f) to Offset(290f, 400f)
    )
    for ((from, to) in arms) {
        drawLine(Outline, from, to, strokeWidth = 48f, cap = StrokeCap.Round)
        drawLine(Orange, from, to, strokeWidth = 44f, cap = StrokeCap.Round)
    }

    // pita film
    val film = Path().apply {
        moveTo(248f, 455f)
        quadraticBezierTo(275f, 450f, 298f, 490f)
        lineTo(282f, 500f)
        quadraticBezierTo(262f, 470f, 242f, 470f)
        close()
    }
    drawPath(film, Color(0xFF25252B))
    drawCircle(Cream, 2.5f, Offset(268f, 468f))
    drawCircle(Cream, 2.5f, Offset(278f, 480f))
    drawCircle(Cream, 2.5f, Offset(288f, 492f))

    // reel
    val c = Offset(200f, 395f)
    drawCircle(ReelRing, 72f, c)
    drawCircle(Color(0xFF3A3C42), 72f, c, style = Stroke(width = 3f))
    drawCircle(ReelDark, 60f, c)
    rotate(reelAngle, pivot = c) {
        for (deg in listOf(90f, 210f, 330f)) {
            val r = Math.toRadians(deg.toDouble())
            val end = Offset(c.x + 36f * cos(r).toFloat(), c.y + 36f * sin(r).toFloat())
            drawLine(Spoke, c, end, strokeWidth = 14f, cap = StrokeCap.Round)
        }
    }
    drawCircle(Hub, 14f, c)
    drawCircle(ReelDark, 6f, c)
    drawCircle(Gold, 2.2f, Offset(191.7f, 364.1f))
    drawCircle(Gold, 2.2f, Offset(200f, 363f))
    drawCircle(Gold, 2.2f, Offset(208.3f, 364.1f))
    drawIntoCanvas { canvas ->
        // panjang busur = r * sudut(rad) -> pusatkan teks
        canvas.nativeCanvas.drawTextOnPath("MOVIE NIGHT", a.topArc, 95.3f, 0f, a.label)
        canvas.nativeCanvas.drawTextOnPath("SERIES", a.bottomArc, 108.9f, 0f, a.label)
    }

    // telapak tangan
    ovalC(108f, 408f, 25f, 25f, Cream)
    ovalC(292f, 408f, 25f, 25f, Cream)
}

private fun DrawScope.drawHead(blink: Float, earAngle: Float, a: CatAssets) {
    // telinga kiri
    filledPath(Path().apply {
        moveTo(100f, 140f); quadraticBezierTo(85f, 60f, 115f, 45f)
        quadraticBezierTo(150f, 70f, 165f, 105f); close()
    }, Orange)
    drawPath(Path().apply {
        moveTo(110f, 125f); quadraticBezierTo(102f, 78f, 118f, 64f)
        quadraticBezierTo(138f, 82f, 150f, 106f); close()
    }, Pink)

    // telinga kanan (berkedut)
    rotate(earAngle, pivot = Offset(270f, 110f)) {
        filledPath(Path().apply {
            moveTo(300f, 140f); quadraticBezierTo(315f, 60f, 285f, 45f)
            quadraticBezierTo(250f, 70f, 235f, 105f); close()
        }, Orange)
        drawPath(Path().apply {
            moveTo(290f, 125f); quadraticBezierTo(298f, 78f, 282f, 64f)
            quadraticBezierTo(262f, 82f, 250f, 106f); close()
        }, Pink)
    }

    // pipi berbulu + kepala + moncong + belang dahi
    ovalC(95f, 210f, 24f, 18f, Orange)
    ovalC(305f, 210f, 24f, 18f, Orange)
    ovalC(200f, 190f, 110f, 95f, Orange)
    ovalC(200f, 240f, 72f, 42f, Cream, outline = false)
    drawPath(Path().apply {
        moveTo(200f, 110f); quadraticBezierTo(228f, 150f, 216f, 190f)
        lineTo(184f, 190f); quadraticBezierTo(172f, 150f, 200f, 110f); close()
    }, Cream)
    drawLine(OrangeDark, Offset(170f, 105f), Offset(176f, 128f), 4f, StrokeCap.Round)
    drawLine(OrangeDark, Offset(230f, 105f), Offset(224f, 128f), 4f, StrokeCap.Round)

    // mata (berkedip)
    for (cx in listOf(155f, 245f)) {
        scale(1f, blink, pivot = Offset(cx, 185f)) {
            drawCircle(EyeOuter, 20f, Offset(cx, 185f))
            drawCircle(EyeInner, 11f, Offset(cx, 185f))
            drawCircle(Color.White, 7f, Offset(cx + 6f, 178f))
            drawCircle(Color.White, 3.5f, Offset(cx - 6f, 193f))
        }
    }

    // hidung, mulut, kumis
    drawPath(Path().apply {
        moveTo(190f, 213f); lineTo(210f, 213f); lineTo(200f, 225f); close()
    }, Pink)
    drawPath(Path().apply {
        moveTo(200f, 225f); quadraticBezierTo(197f, 238f, 183f, 236f)
        moveTo(200f, 225f); quadraticBezierTo(203f, 238f, 217f, 236f)
    }, Outline, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
    drawLine(Whisker, Offset(140f, 225f), Offset(70f, 215f), 1.8f, StrokeCap.Round)
    drawLine(Whisker, Offset(140f, 235f), Offset(70f, 240f), 1.8f, StrokeCap.Round)
    drawLine(Whisker, Offset(260f, 225f), Offset(330f, 215f), 1.8f, StrokeCap.Round)
    drawLine(Whisker, Offset(260f, 235f), Offset(330f, 240f), 1.8f, StrokeCap.Round)

    // kalung, pita, tag
    drawRoundRect(Blue, Offset(138f, 287f), Size(124f, 18f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(9f, 9f))
    drawCircle(BlueTag, 11f, Offset(214f, 325f))
    drawCircle(Color(0xFF2E7FB0), 11f, Offset(214f, 325f), style = Stroke(width = 2f))
    drawPath(Path().apply {
        moveTo(200f, 297f); lineTo(168f, 282f); lineTo(168f, 314f); close()
        moveTo(200f, 297f); lineTo(232f, 282f); lineTo(232f, 314f); close()
    }, Bow)
    drawCircle(Color(0xFF5A3B2D), 8f, Offset(200f, 297f))

    // topi
    rotate(-8f, pivot = Offset(205f, 70f)) {
        drawPath(Path().apply {
            moveTo(156f, 98f); quadraticBezierTo(158f, 50f, 205f, 46f)
            quadraticBezierTo(252f, 50f, 254f, 98f); close()
        }, CapColor)
        drawOval(CapBrim, Offset(148f, 88f), Size(120f, 22f))
        drawRoundRect(
            Color(0xFFF3E3C3), Offset(192f, 58f), Size(26f, 24f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f, 5f)
        )
        drawIntoCanvas { it.nativeCanvas.drawText("S", 205f, 77f, a.badge) }
    }
}
