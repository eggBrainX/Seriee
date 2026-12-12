package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/* ---------- Palette ---------- */
private val Ink = Color(0xFF46342D)
private val Fur = Color(0xFFD7C5B1)
private val EarInner = Color(0xFFC3AB9D)
private val Patch = Color(0xFFE6D6C3)
private val Muzzle = Color(0xFFF6E5D3)
private val NosePink = Color(0xFFF4A9A8)
private val LedgeColor = Color(0xFFFBE8D6)
private val Grain = Color(0xFFDCC7B2)

private const val LINE = 3.2f
private val Round = StrokeCap.Round

/* ---------- Static paths ---------- */

/** Kepala + kedua telinga = SATU path tertutup, jadi telinga menyatu sempurna dengan kepala. */
private val HeadPath = Path().apply {
    moveTo(200f, 99f)
    cubicTo(180f, 99f, 160f, 102f, 148f, 108f)
    cubicTo(125f, 82f, 100f, 58f, 80f, 48f)
    cubicTo(72f, 45f, 62f, 47f, 56f, 60f)
    cubicTo(50f, 75f, 49f, 105f, 55f, 145f)
    cubicTo(56f, 158f, 60f, 172f, 62f, 183f)
    cubicTo(54f, 215f, 52f, 245f, 62f, 270f)
    cubicTo(66f, 282f, 72f, 292f, 76f, 300f)
    lineTo(76f, 332f)
    lineTo(324f, 332f)
    lineTo(324f, 300f)
    cubicTo(328f, 292f, 334f, 282f, 338f, 270f)
    cubicTo(348f, 245f, 346f, 215f, 338f, 183f)
    cubicTo(340f, 172f, 344f, 158f, 345f, 145f)
    cubicTo(351f, 105f, 350f, 75f, 344f, 60f)
    cubicTo(338f, 47f, 328f, 45f, 320f, 48f)
    cubicTo(300f, 58f, 275f, 82f, 252f, 108f)
    cubicTo(240f, 102f, 220f, 99f, 200f, 99f)
    close()
}
private val EarInnerPath = Path().apply {
    moveTo(72f, 60f)
    cubicTo(61f, 88f, 59f, 128f, 80f, 165f)
    cubicTo(92f, 148f, 108f, 132f, 128f, 122f)
    lineTo(130f, 113f)
    cubicTo(110f, 88f, 92f, 68f, 72f, 60f)
    close()
}
private val EarArc = Path().apply {
    moveTo(80f, 165f)
    cubicTo(92f, 148f, 108f, 132f, 128f, 122f)
}
private val CheekStripeTop = Path().apply {
    moveTo(56f, 222f)
    cubicTo(75f, 212f, 88f, 208f, 104f, 209f)
    cubicTo(100f, 213f, 92f, 217f, 84f, 224f)
    cubicTo(74f, 232f, 66f, 238f, 56f, 245f)
    close()
}
private val CheekStripeBottom = Path().apply {
    moveTo(58f, 265f)
    cubicTo(75f, 258f, 90f, 250f, 102f, 247f)
    cubicTo(96f, 252f, 88f, 258f, 80f, 264f)
    cubicTo(74f, 268f, 68f, 272f, 60f, 277f)
    close()
}
private val SideStripe = Path().apply {
    moveTo(168f, 106f)
    cubicTo(175f, 116f, 177f, 128f, 173f, 138f)
    cubicTo(170f, 145f, 166f, 148f, 161f, 150f)
    cubicTo(163f, 135f, 164f, 120f, 168f, 106f)
    close()
}
private val SideBranch = Path().apply {
    moveTo(176f, 132f)
    cubicTo(183f, 146f, 186f, 160f, 188f, 176f)
}
private val CenterStripe = Path().apply {
    moveTo(186f, 104f); lineTo(213f, 104f)
    cubicTo(210f, 125f, 206f, 148f, 200f, 168f)
    cubicTo(194f, 148f, 190f, 125f, 186f, 104f)
    close()
}
private val MuzzlePath = Path().apply {
    moveTo(140f, 300f)
    cubicTo(138f, 280f, 150f, 270f, 170f, 263f)
    cubicTo(186f, 257f, 214f, 257f, 230f, 263f)
    cubicTo(250f, 270f, 262f, 280f, 260f, 300f)
    lineTo(252f, 332f); lineTo(148f, 332f)
    close()
}
private val NosePath = Path().apply {
    moveTo(179f, 252f)
    cubicTo(181f, 247f, 190f, 246f, 200f, 246f)
    cubicTo(210f, 246f, 219f, 247f, 221f, 252f)
    cubicTo(222f, 257f, 216f, 260f, 211f, 260f)
    cubicTo(208f, 261f, 207f, 263f, 207f, 266f)
    cubicTo(207f, 270f, 204f, 273f, 200f, 274f)
    cubicTo(196f, 273f, 193f, 270f, 193f, 266f)
    cubicTo(193f, 263f, 192f, 261f, 189f, 260f)
    cubicTo(184f, 260f, 178f, 257f, 179f, 252f)
    close()
}
private val MouthPath = Path().apply {
    moveTo(200f, 274f); lineTo(200f, 283f)
    cubicTo(198f, 292f, 188f, 297f, 178f, 296f)
    cubicTo(173f, 295f, 169f, 293f, 166f, 290f)
    moveTo(200f, 283f)
    cubicTo(202f, 292f, 212f, 297f, 222f, 296f)
    cubicTo(227f, 295f, 231f, 293f, 234f, 290f)
}
private val WhiskerPath = Path().apply {
    moveTo(26f, 258f); cubicTo(60f, 252f, 100f, 250f, 165f, 264f)
    moveTo(68f, 275f); cubicTo(86f, 271f, 100f, 270f, 108f, 268f)
    moveTo(118f, 270f); cubicTo(133f, 270f, 148f, 271f, 157f, 271f)
    moveTo(36f, 287f); cubicTo(50f, 280f, 62f, 276f, 68f, 275f)
    moveTo(137f, 285f); cubicTo(148f, 280f, 158f, 277f, 166f, 275f)
}
private val PawToes = Path().apply {
    moveTo(87f, 312f); cubicTo(90f, 326f, 87f, 332f, 93f, 341f)
    moveTo(124f, 310f); cubicTo(129f, 322f, 128f, 332f, 122f, 341f)
}
private val LedgeGrain = Path().apply {
    moveTo(170f, 335f); cubicTo(200f, 334f, 230f, 336f, 259f, 336f)
    moveTo(0f, 350f); cubicTo(20f, 349f, 40f, 350f, 50f, 350f)
    moveTo(33f, 371f); cubicTo(90f, 369f, 150f, 372f, 197f, 372f)
    moveTo(275f, 371f); cubicTo(320f, 369f, 360f, 370f, 393f, 369f)
    moveTo(0f, 385f); cubicTo(40f, 384f, 90f, 386f, 122f, 385f)
    moveTo(224f, 386f); cubicTo(270f, 384f, 320f, 387f, 344f, 386f)
    moveTo(340f, 349f); cubicTo(360f, 348f, 380f, 349f, 400f, 349f)
}

/* ---------- Helpers ---------- */
private fun DrawScope.mirrored(block: DrawScope.() -> Unit) =
    scale(-1f, 1f, pivot = Offset(200f, 0f), block = block)

private fun DrawScope.oval(cx: Float, cy: Float, rx: Float, ry: Float, color: Color) =
    drawOval(color, Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))

private fun DrawScope.ovalLine(cx: Float, cy: Float, rx: Float, ry: Float) =
    drawOval(Ink, Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2), style = Stroke(LINE))

private fun DrawScope.inkLine(path: Path, width: Float = LINE) =
    drawPath(path, Ink, style = Stroke(width, cap = Round, join = StrokeJoin.Round))

private fun DrawScope.sideMarks() {
    drawPath(EarInnerPath, EarInner)
    inkLine(EarArc, 3.8f)
    rotate(18f, pivot = Offset(125f, 228f)) { oval(125f, 228f, 40f, 22f, Patch) }
    rotate(-12f, pivot = Offset(168f, 208f)) { oval(168f, 208f, 11f, 24f, Patch) }
    drawPath(CheekStripeTop, Ink)
    drawPath(CheekStripeBottom, Ink)
    drawPath(SideStripe, Ink)
    inkLine(SideBranch, 4.5f)
    rotate(-8f, pivot = Offset(159f, 170f)) { oval(159f, 170f, 6.5f, 12f, Ink) }
}

private fun DrawScope.eye(cx: Float, irisDx: Float, blink: Float, gx: Float, gy: Float) {
    scale(1f, blink, pivot = Offset(cx, 217f)) {
        oval(cx, 217f, 29.5f, 29f, Color.White)
        ovalLine(cx, 217f, 29.5f, 29f)
        translate(gx, gy) {
            drawCircle(Ink, 22f, Offset(cx + irisDx, 218f))
            drawCircle(Color.White, 7f, Offset(cx + irisDx - 9f, 210f))
        }
    }
}

private fun DrawScope.whiskers(twitch: Float) {
    rotate(twitch, pivot = Offset(150f, 268f)) {
        inkLine(WhiskerPath, 2.6f)
    }
}

private fun DrawScope.paw(lift: Float) {
    translate(top = lift) {
        rotate(-8f, pivot = Offset(107f, 312f)) {
            oval(107f, 312f, 47f, 34f, Fur)
            ovalLine(107f, 312f, 47f, 34f)
        }
        inkLine(PawToes)
    }
}


/* ---------- Seriee entry point ---------- */
/**
 * Mungkis, Seriee's mascot — the owner's peeking-cat design: a tabby
 * kitten peeking over a ledge, paws draped on top. On arrival it peeks
 * up once; then it blinks, breathes, glances around, and its whiskers
 * and paws stir.
 */
@Composable
fun SerieeMascot(modifier: Modifier = Modifier) {
    FlatPeekingCat(modifier.size(190.dp))
}

private data class MascotIdle(
    val tilt: Float,
    val breathe: Float,
    val blink: Float,
    val gazeX: Float,
    val gazeY: Float,
    val whisker: Float,
    val pawL: Float,
    val pawR: Float
)

/* ---------- Public composable ---------- */
@Composable
fun FlatPeekingCat(
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    // Reduce Motion (#183): Egi's cat rests in its final pose — no peek
    // intro and no idle loop. The drawing below is untouched.
    val effectiveAnimate = animate && !LocalReduceMotion.current && LocalAnimationsActive.current
    // Intro mengintip (sekali jalan)
    val peek = remember { Animatable(if (effectiveAnimate) 110f else 0f) }
    LaunchedEffect(effectiveAnimate) {
        if (effectiveAnimate) peek.animateTo(0f, tween(1100, easing = CubicBezierEasing(.22f, 1f, .36f, 1f)))
        else peek.snapTo(0f)
    }

    // Idle loop values; under Reduce Motion they rest at their neutral pose
    // and no infinite transition is started at all.
    val idle = if (effectiveAnimate) {
        val t = rememberInfiniteTransition(label = "flatPeekingCat")

        val tilt by t.animateFloat(
            -1.2f, 1.2f,
            infiniteRepeatable(tween(5000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "tilt",
        )
        val breathe by t.animateFloat(
            1f, 1.012f,
            infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
        )
        val blink by t.animateFloat(
            1f, 1f,
            infiniteRepeatable(keyframes {
                durationMillis = 4500
                1f at 0
                1f at 4140
                0.08f at 4300 using FastOutSlowInEasing
                1f at 4460 using FastOutSlowInEasing
                1f at 4500
            }), label = "blink",
        )
        val gazeX by t.animateFloat(
            0f, 0f,
            infiniteRepeatable(keyframes {
                durationMillis = 8000
                0f at 0
                0f at 800
                -4f at 2000 using FastOutSlowInEasing
                -4f at 3000
                4f at 4400 using FastOutSlowInEasing
                4f at 5800
                0f at 7200 using FastOutSlowInEasing
                0f at 8000
            }), label = "gazeX",
        )
        val gazeY by t.animateFloat(
            0f, 0f,
            infiniteRepeatable(keyframes {
                durationMillis = 8000
                0f at 0
                0f at 800
                1f at 2000 using FastOutSlowInEasing
                1f at 3000
                -1f at 4400 using FastOutSlowInEasing
                -1f at 5800
                0f at 7200 using FastOutSlowInEasing
                0f at 8000
            }), label = "gazeY",
        )
        val whisker by t.animateFloat(
            0f, 2.5f,
            infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "whisker",
        )
        val pawL by t.animateFloat(
            0f, 0f,
            infiniteRepeatable(keyframes {
                durationMillis = 6000
                0f at 0
                0f at 4200
                -3f at 4560 using FastOutSlowInEasing
                0f at 4920 using FastOutSlowInEasing
                0f at 6000
            }), label = "pawL",
        )
        val pawR by t.animateFloat(
            0f, 0f,
            infiniteRepeatable(keyframes {
                durationMillis = 7000
                0f at 0
                0f at 4900
                -3f at 5320 using FastOutSlowInEasing
                0f at 5740 using FastOutSlowInEasing
                0f at 7000
            }), label = "pawR",
        )
        MascotIdle(tilt, breathe, blink, gazeX, gazeY, whisker, pawL, pawR)
    } else {
        MascotIdle(0f, 1f, 1f, 0f, 0f, 0f, 0f, 0f)
    }
    val (tilt, breathe, blink, gazeX, gazeY, whisker, pawL, pawR) = idle

    Canvas(modifier = modifier) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            val pivot = Offset(200f, 319f)

            // ---- HEAD ----
            translate(top = peek.value) {
                rotate(if (effectiveAnimate) tilt else 0f, pivot = pivot) {
                    scale(1f, if (effectiveAnimate) breathe else 1f, pivot = pivot) {
                        drawPath(HeadPath, Fur)

                        sideMarks()
                        mirrored { sideMarks() }
                        drawPath(CenterStripe, Ink)
                        drawPath(MuzzlePath, Muzzle)

                        val b = if (effectiveAnimate) blink else 1f
                        val gx = if (effectiveAnimate) gazeX else 0f
                        val gy = if (effectiveAnimate) gazeY else 0f
                        eye(143f, 3f, b, gx, gy)
                        eye(257f, -3f, b, gx, gy)

                        drawPath(NosePath, NosePink)
                        drawPath(NosePath, Ink, style = Stroke(LINE, join = StrokeJoin.Round))
                        inkLine(MouthPath)

                        // outline terakhir: telinga + kepala terbaca sebagai satu bentuk
                        drawPath(HeadPath, Ink, style = Stroke(LINE, join = StrokeJoin.Round))

                        whiskers(if (effectiveAnimate) whisker else 0f)
                        mirrored { whiskers(if (effectiveAnimate) -whisker else 0f) }
                    }
                }
            }

            // ---- LEDGE ----
            drawRect(LedgeColor, Offset(0f, 319f), Size(400f, 81f))
            drawLine(Ink, Offset(0f, 319f), Offset(400f, 319f), LINE)
            drawPath(LedgeGrain, Grain, style = Stroke(2.4f, cap = Round))

            // ---- PAWS ----
            paw(if (effectiveAnimate) pawL else 0f)
            mirrored { paw(if (effectiveAnimate) pawR else 0f) }
        }
    }
}
