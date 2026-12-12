package com.seriee.app.ui

import android.graphics.Paint as NativePaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import com.seriee.app.R
import kotlin.math.PI
import kotlin.math.sin

// ---------- Warna ----------
private val Dark = Color(0xFF40251A)
private val Amber = Color(0xFFF2AE45)
private val Paper = Color(0xFFFDF4E3)
private val Fur = Color(0xFFC9B29B)
private val EarIn = Color(0xFFB8967D)
private val Patch = Color(0xFFD9C5AB)
private val Muzzle = Color(0xFFF2DFCB)
private val NoseC = Color(0xFFF4959B)
private val Wood = Color(0xFFE8BE8A)
private val WoodShadow = Color(0xFFC08F5A)
private val Grain = Color(0xFFC28F5E)
private val TearFill = Color(0xFF8FD3F4)
private val TearEdge = Color(0xFF5BAFD6)

// ---------- Bentuk (path SVG, koordinat 400x400) ----------
private fun String.toPath(): Path = PathParser().parsePathString(this).toPath()

private class NotFoundShapes {
    val head = "M75,256 C63,230 62,195 68,160 L40,102 C32,92 33,80 44,75 C70,70 105,78 130,89 C158,70 242,68 270,87 C296,78 330,70 356,75 C367,80 368,92 360,102 L332,160 C338,195 337,230 327,258 L322,300 L80,300 Z".toPath()
    val earL = "M54,90 C80,92 110,98 131,104 C112,118 100,135 93,148 C70,130 58,110 54,90 Z".toPath()
    val earR = "M346,90 C320,92 290,98 269,104 C288,118 300,135 307,148 C330,130 342,110 346,90 Z".toPath()
    val earLines = "M131,100 C115,112 105,127 98,143 M269,100 C285,112 295,127 302,143".toPath()
    val stripes = "M188,81 Q200,79 212,81 L201,141 Z M170,83 C179,94 181,108 180,118 C174,126 168,126 164,124 C166,108 168,95 170,83 Z M230,83 C221,94 219,108 220,118 C226,126 232,126 236,124 C234,108 232,95 230,83 Z M66,191 C80,186 98,183 110,182 C97,196 80,209 66,215 Z M334,191 C320,186 302,183 290,182 C303,196 320,209 334,215 Z M68,236 L108,218 C98,232 82,244 68,251 Z M332,236 L292,218 C302,232 318,244 332,251 Z".toPath()
    val stripeLines = "M177,119 C186,133 189,150 191,166 M223,119 C214,133 211,150 209,166".toPath()
    val brows = "M145,172 C152,167 158,163 165,161 M235,161 C242,163 248,167 256,172".toPath()
    val lidL = "M100,140 L190,140 L190,168.2 L100,188.9 Z".toPath()
    val lidR = "M302,140 L212,140 L212,168.2 L302,188.9 Z".toPath()
    val lidLineL = "M100,188.9 L190,168.2".toPath()
    val lidLineR = "M302,188.9 L212,168.2".toPath()
    val nose = "M183,224 C183,215 192,217 202,217 C212,217 221,215 221,224 C221,232 211,236 207,240 C206,245 202,247 198,246 C195,244 195,241 195,239 C190,236 183,232 183,224 Z".toPath()
    val mouth = "M202,247 L202,254 M178,264 C186,255 196,253 202,254 C208,253 218,255 224,264".toPath()
    val whiskers = "M52,223 C100,216 150,222 185,232 M60,251 C90,244 110,240 130,236 M138,238 L176,240 M348,223 C300,216 250,222 215,232 M340,251 C310,244 290,240 270,236 M262,238 L224,240".toPath()
    val toesL = "M93,279 C94,291 97,300 100,307 M129,277 C133,290 131,300 127,307".toPath()
    val toesR = "M307,279 C306,291 303,300 300,307 M271,277 C267,290 269,300 273,307".toPath()
    val grain = "M175,301 L240,303 M118,335 L165,336 M240,352 L300,352 M110,368 L175,369 M270,372 L330,370".toPath()
    val tear = "M138,220 C134,226 133,230 138,233 C143,230 142,226 138,220 Z".toPath()
    val disc = Path().apply { addOval(Rect(Offset(200f, 200f), 181.4f)) }
    val eyeClipL = Path().apply { addOval(Rect(Offset(147f, 190f), 28f)) }
    val eyeClipR = Path().apply { addOval(Rect(Offset(255f, 190f), 28f)) }
}

private class NotFoundTextAssets(val label: String) {
    val paint = NativePaint().apply {
        isAntiAlias = true
        color = Dark.toArgb()
        style = NativePaint.Style.FILL_AND_STROKE
        strokeWidth = 1f
        strokeJoin = NativePaint.Join.ROUND
        typeface = Typeface.DEFAULT_BOLD
        textSize = 32f
        textAlign = NativePaint.Align.CENTER
        // rapatkan huruf agar lebar teks = 160 satuan (mirip desain)
        textScaleX = 1f
        textScaleX = 160f / measureText(label)
    }
    // busur teks: radius 138 di sekitar (200,200), mulai 215 derajat, sapuan 110 derajat
    val arc = AndroidPath().apply { addArc(RectF(62f, 62f, 338f, 338f), 215f, 110f) }
}

/**
 * Animasi "file tidak ditemukan": kucing sedih celingukan mencari (mata menyapu kiri-kanan),
 * lalu menggeleng, tanda X bergetar dan tulisan NOT FOUND berdenyut. Air mata menetes.
 */
@Composable
fun NotFoundCat(modifier: Modifier = Modifier) {
    val shapes = remember { NotFoundShapes() }
    val label = stringResource(R.string.cat_not_found)
    val text = remember(label) { NotFoundTextAssets(label) }
    if (LocalReduceMotion.current || !LocalAnimationsActive.current) {
        Canvas(modifier = modifier.aspectRatio(1f)) {
            val s = size.minDimension / 400f
            scale(s, s, pivot = Offset.Zero) {
                drawNotFoundCat(
                    sh = shapes, text = text, sag = 0f, headTilt = 0f, blink = 1f,
                    lookX = 0f, ear = 0f, pawL = 0f, pawR = 3f, xRot = 0f,
                    pulse = 0f, tearT = 0f, tearAlpha = 0f
                )
            }
        }
        return
    }
    val t = rememberInfiniteTransition(label = "notfound")

    // satu siklus 4 detik: mencari -> menggeleng -> diam
    val cycle by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "cycle"
    )
    val sag by t.animateFloat(
        0f, 3f, infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sag"
    )
    val idle by t.animateFloat(
        0f, 3f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "idle"
    )
    // kepala: celingukan lalu menggeleng
    val headTilt by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 4000
            0f at 0
            -4f at 480
            -4f at 1000
            4f at 1600
            4f at 2080
            0f at 2400
            -6f at 2480
            6f at 2640
            -5f at 2800
            4f at 2960
            0f at 3120
        }), label = "headTilt"
    )
    // bola mata menyapu kiri-kanan
    val lookX by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 4000
            0f at 0
            -5f at 480
            -5f at 1000
            5f at 1600
            5f at 2080
            0f at 2400
        }), label = "lookX"
    )
    val blink by t.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 4000
            1f at 0
            1f at 3440
            0.06f at 3560
            1f at 3680
        }), label = "blink"
    )
    val ear by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 4000
            0f at 0
            0f at 3200
            -2.5f at 3400
            2f at 3640
            0f at 3760
        }), label = "ear"
    )

    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }

    // fase menggeleng: cycle 0.62 .. 0.78
    val tugT = ((cycle - 0.62f) / 0.16f).coerceIn(0f, 1f)
    val xRot = sin(tugT * 2f * PI.toFloat() * 2.5f) * 12f * (1f - tugT)
    val pulse = sin(tugT * PI.toFloat())
    val tearT = ((cycle - 0.2f) / 0.35f).coerceIn(0f, 1f)
    val tearAlpha = when {
        cycle < 0.20f -> 0f
        cycle < 0.27f -> (cycle - 0.20f) / 0.07f
        cycle < 0.47f -> 1f
        cycle < 0.55f -> (0.55f - cycle) / 0.08f
        else -> 0f
    }

    Canvas(modifier = modifier.aspectRatio(1f)) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            scale(0.25f + 0.75f * enter.value, pivot = Offset(200f, 200f)) {
                drawNotFoundCat(
                    sh = shapes, text = text,
                    sag = sag, headTilt = headTilt, blink = blink, lookX = lookX, ear = ear,
                    pawL = idle, pawR = 3f - idle,
                    xRot = xRot, pulse = pulse, tearT = tearT, tearAlpha = tearAlpha
                )
            }
        }
    }
}

private fun DrawScope.fillStroke(p: Path, fill: Color, w: Float) {
    drawPath(p, fill)
    drawPath(p, Dark, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.line(p: Path, w: Float, color: Color = Dark) {
    drawPath(p, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawEye(
    cx: Float, clip: Path, lid: Path, lidLine: Path, side: Float, blink: Float, lookX: Float
) {
    scale(1f, blink, pivot = Offset(cx, 190f)) {
        drawCircle(Color.White, 28f, Offset(cx, 190f))
        val pc = Offset(cx + lookX, 191f + kotlin.math.abs(lookX) * 0.2f)
        drawCircle(Dark, 19f, pc)
        drawCircle(Color.White, 5.5f, Offset(pc.x - 6f, pc.y - 8f))
        drawCircle(Color.White, 3f, Offset(pc.x + 9f, pc.y + 9f))
        // kelopak mata miring (sedih)
        clipPath(clip) {
            drawPath(lid, Fur)
            line(lidLine, 3f)
        }
        drawCircle(Dark, 28f, Offset(cx, 190f), style = Stroke(3f))
    }
}

private fun DrawScope.drawNotFoundCat(
    sh: NotFoundShapes, text: NotFoundTextAssets,
    sag: Float, headTilt: Float, blink: Float, lookX: Float, ear: Float,
    pawL: Float, pawR: Float, xRot: Float, pulse: Float, tearT: Float, tearAlpha: Float
) {
    val c = Offset(200f, 200f)

    // cincin
    drawCircle(Dark, 193f, c)
    drawCircle(Amber, 190.3f, c)
    drawCircle(Dark, 183.6f, c)
    drawCircle(Paper, 181.4f, c)

    // tulisan NOT FOUND (berdenyut saat menggeleng)
    scale(1f + 0.06f * pulse, pivot = Offset(200f, 70f)) {
        drawIntoCanvas { canvas ->
            // 138 * 110 derajat dalam radian / 2 = pusat busur
            canvas.nativeCanvas.drawTextOnPath(text.label, text.arc, 132.5f, 0f, text.paint)
        }
    }

    // kepala
    translate(0f, sag) {
        rotate(headTilt, pivot = Offset(200f, 290f)) {
            fillStroke(sh.head, Fur, 3.5f)
            rotate(ear, pivot = Offset(93f, 148f)) { drawPath(sh.earL, EarIn) }
            rotate(-ear, pivot = Offset(307f, 148f)) { drawPath(sh.earR, EarIn) }
            line(sh.earLines, 2.5f)

            drawOval(Patch, Offset(95f, 170f), Size(72f, 52f))
            drawOval(Patch, Offset(235f, 170f), Size(72f, 52f))
            drawOval(Muzzle, Offset(148f, 232f), Size(104f, 60f))

            drawPath(sh.stripes, Dark)
            drawPath(sh.stripes, Dark, style = Stroke(1.5f, join = StrokeJoin.Round))
            line(sh.stripeLines, 2.5f)
            translate(0f, -3f * pulse) { line(sh.brows, 7f) }

            drawEye(147f, sh.eyeClipL, sh.lidL, sh.lidLineL, -1f, blink, lookX)
            drawEye(255f, sh.eyeClipR, sh.lidR, sh.lidLineR, 1f, blink, lookX)

            translate(0f, 14f * tearT) {
                drawPath(sh.tear, TearFill, alpha = tearAlpha)
                drawPath(sh.tear, TearEdge, alpha = tearAlpha, style = Stroke(1.5f, join = StrokeJoin.Round))
            }

            fillStroke(sh.nose, NoseC, 3f)
            line(sh.mouth, 3.5f)
            line(sh.whiskers, 2.5f)
        }
    }

    // meja kayu
    clipPath(sh.disc) {
        drawRect(Wood, Offset(0f, 286f), Size(400f, 120f))
        drawLine(Dark, Offset(0f, 286f), Offset(400f, 286f), strokeWidth = 3f)
        line(sh.grain, 2f, Grain)
        drawOval(WoodShadow, Offset(67f, 258f), Size(92f, 68f))
        drawOval(WoodShadow, Offset(241f, 258f), Size(92f, 68f))
    }

    // tanda X (bergetar saat menggeleng)
    val xc = Offset(200f, 329f)
    scale(1f + 0.1f * pulse, pivot = xc) {
        rotate(xRot, pivot = xc) {
            drawLine(Dark, Offset(178f, 306f), Offset(222f, 352f), strokeWidth = 17f, cap = StrokeCap.Round)
            drawLine(Dark, Offset(222f, 306f), Offset(178f, 352f), strokeWidth = 17f, cap = StrokeCap.Round)
        }
    }

    // kaki depan
    translate(0f, pawL) {
        drawOval(Fur, Offset(67f, 246f), Size(92f, 68f))
        drawOval(Dark, Offset(67f, 246f), Size(92f, 68f), style = Stroke(3.5f))
        line(sh.toesL, 3f)
    }
    translate(0f, pawR) {
        drawOval(Fur, Offset(241f, 246f), Size(92f, 68f))
        drawOval(Dark, Offset(241f, 246f), Size(92f, 68f), style = Stroke(3.5f))
        line(sh.toesR, 3f)
    }
}
