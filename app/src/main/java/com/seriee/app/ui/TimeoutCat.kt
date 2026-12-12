package com.seriee.app.ui

import android.graphics.Paint as NativePaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.ui.geometry.CornerRadius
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

// ---------- Bentuk (path SVG, koordinat 400x400) ----------
private fun String.toPath(): Path = PathParser().parsePathString(this).toPath()

private class TimeoutShapes {
    val head = "M75,256 C63,230 62,195 68,160 L40,102 C32,92 33,80 44,75 C70,70 105,78 130,89 C158,70 242,68 270,87 C296,78 330,70 356,75 C367,80 368,92 360,102 L332,160 C338,195 337,230 327,258 L322,300 L80,300 Z".toPath()
    val earL = "M54,90 C80,92 110,98 131,104 C112,118 100,135 93,148 C70,130 58,110 54,90 Z".toPath()
    val earR = "M346,90 C320,92 290,98 269,104 C288,118 300,135 307,148 C330,130 342,110 346,90 Z".toPath()
    val earLines = "M131,100 C115,112 105,127 98,143 M269,100 C285,112 295,127 302,143".toPath()
    val stripes = "M188,81 Q200,79 212,81 L201,141 Z M170,83 C179,94 181,108 180,118 C174,126 168,126 164,124 C166,108 168,95 170,83 Z M230,83 C221,94 219,108 220,118 C226,126 232,126 236,124 C234,108 232,95 230,83 Z M66,191 C80,186 98,183 110,182 C97,196 80,209 66,215 Z M334,191 C320,186 302,183 290,182 C303,196 320,209 334,215 Z M68,236 L108,218 C98,232 82,244 68,251 Z M332,236 L292,218 C302,232 318,244 332,251 Z".toPath()
    val stripeLines = "M177,119 C186,133 189,150 191,166 M223,119 C214,133 211,150 209,166".toPath()
    val brows = "M145,172 C152,167 158,163 165,161 M235,161 C242,163 248,167 256,172".toPath()
    val lidL = "M90,140 L200,140 L200,175 L90,199.7 Z".toPath()
    val lidR = "M312,140 L202,140 L202,175 L312,199.7 Z".toPath()
    val lidLineL = "M90,199.7 L200,175".toPath()
    val lidLineR = "M312,199.7 L202,175".toPath()
    val nose = "M183,224 C183,215 192,217 202,217 C212,217 221,215 221,224 C221,232 211,236 207,240 C206,245 202,247 198,246 C195,244 195,241 195,239 C190,236 183,232 183,224 Z".toPath()
    val mouth = "M202,247 L202,254 M178,264 C186,255 196,253 202,254 C208,253 218,255 224,264".toPath()
    val whiskers = "M52,223 C100,216 150,222 185,232 M60,251 C90,244 110,240 130,236 M138,238 L176,240 M348,223 C300,216 250,222 215,232 M340,251 C310,244 290,240 270,236 M262,238 L224,240".toPath()
    val toesL = "M93,279 C94,291 97,300 100,307 M129,277 C133,290 131,300 127,307".toPath()
    val toesR = "M307,279 C306,291 303,300 300,307 M271,277 C267,290 269,300 273,307".toPath()
    val grain = "M175,301 L240,303 M118,335 L165,336 M240,352 L300,352 M110,368 L175,369 M270,372 L330,370".toPath()
    val disc = Path().apply { addOval(Rect(Offset(200f, 200f), 181.4f)) }
    val eyeClipL = Path().apply { addOval(Rect(Offset(147f, 187f), 28f)) }
    val eyeClipR = Path().apply { addOval(Rect(Offset(255f, 187f), 28f)) }
    val wifi1 = "M191.1,330.2 A9,9 0 0 1 204.9,330.2".toPath()
    val wifi2 = "M183.4,323.8 A19,19 0 0 1 212.6,323.8".toPath()
    val wifi3 = "M175.8,317.4 A29,29 0 0 1 220.2,317.4".toPath()
    val hourFrame = "M141,319.5 H162 V324 C162,329 155,333 153,335 C155,337 162,341 162,346 V350.5 H141 V346 C141,341 148,337 150,335 C148,333 141,329 141,324 Z".toPath()
    val sandTop = "M143,320 L160,320 C158,325 154,328 151.5,329 C149,328 145,325 143,320 Z".toPath()
    val sandBot = "M143,350 L160,350 C158,345 154,342 151.5,341 C149,342 145,345 143,350 Z".toPath()
    val clockFace = "M258,349 A16,16 0 1 1 267.5,339.5".toPath()
}

private class TimeoutTextAssets(val label: String) {
    val paint = NativePaint().apply {
        isAntiAlias = true
        color = Dark.toArgb()
        style = NativePaint.Style.FILL_AND_STROKE
        strokeWidth = 1f
        strokeJoin = NativePaint.Join.ROUND
        typeface = Typeface.DEFAULT_BOLD
        textSize = 30f
        textAlign = NativePaint.Align.CENTER
        // rapatkan huruf agar lebar teks = 190 satuan (sesuai desain SVG)
        textScaleX = 190f / measureText(label)
    }
    // busur teks: radius 150 di sekitar (200,200), dari 215 derajat sapuan 110 derajat
    val arc = AndroidPath().apply { addArc(RectF(50f, 50f, 350f, 350f), 215f, 110f) }
}

// kurva bantu untuk fase-fase di dalam satu siklus
private fun ramp(c: Float, a: Float, b: Float): Float = ((c - a) / (b - a)).coerceIn(0f, 1f)
private fun tri(c: Float, a: Float, peak: Float, b: Float): Float = when {
    c <= a || c >= b -> 0f
    c < peak -> ramp(c, a, peak)
    else -> 1f - ramp(c, peak, b)
}

/**
 * Animasi "koneksi timeout": kucing mengantuk menunggu (kepala makin
 * menunduk, kelopak turun), lalu kaget saat koneksi gagal — alis naik,
 * busur wifi padam, lencana X bergetar — lalu mengetuk meja tidak sabar.
 * Jam pasir berputar tiap siklus 5 detik, jarum menit jam terus berputar.
 * Dikonversi dari SVG sang maintainer; muncul memantul saat pertama tampil.
 */
@Composable
fun TimeoutCat(modifier: Modifier = Modifier) {
    val shapes = remember { TimeoutShapes() }
    val label = stringResource(R.string.cat_connection_timeout)
    val text = remember(label) { TimeoutTextAssets(label) }
    if (LocalReduceMotion.current || !LocalAnimationsActive.current) {
        Canvas(modifier = modifier.aspectRatio(1f)) {
            val s = size.minDimension / 400f
            scale(s, s, pivot = Offset.Zero) {
                drawTimeoutCat(
                    sh = shapes, text = text, nodY = 0f, nodR = 0f, droop = 1f,
                    blink = 1f, ear = 0f, pawBob = 0f, browLift = 0f, txtPulse = 0f,
                    tapL = 0f, tapR = 0f, w1 = 0.25f, w2 = 0.25f, w3 = 0.25f,
                    xbScale = 1f, xbRot = 0f, exScale = 1f, flip = 0f,
                    sandTopScale = 1f, sandBotScale = 0f, streamAlpha = 1f, minuteRot = 0f
                )
            }
        }
        return
    }
    val t = rememberInfiniteTransition(label = "timeout")

    // satu siklus 5 detik: mengantuk -> kaget "timeout" -> mengetuk meja
    val cycle by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "cycle"
    )
    val nodY by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            0f at 0
            0f at 500
            5f at 2000
            5f at 2750
            -2f at 2900
            0f at 3300
            0f at 5000
        }), label = "nodY"
    )
    val nodR by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            0f at 0
            0f at 500
            2.5f at 2000
            2.5f at 2750
            -1f at 2900
            0f at 3300
            0f at 5000
        }), label = "nodR"
    )
    val droop by t.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            1f at 0
            1f at 500
            0.65f at 2000
            0.65f at 2750
            1.1f at 2900
            1f at 3300
            1f at 5000
        }), label = "droop"
    )
    val blink by t.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            1f at 0
            1f at 4500
            0.06f at 4650
            1f at 4800
            1f at 5000
        }), label = "blink"
    )
    val ear by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            0f at 0
            0f at 3500
            -2.5f at 3700
            2f at 4000
            0f at 5000
        }), label = "ear"
    )
    val pawBob by t.animateFloat(
        0f, 3f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pawBob"
    )

    // efek masuk (memantul, sedikit miring seperti desain SVG)
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }

    // fase-fase turunan dari siklus
    val browLift = when {
        cycle < 0.56f -> 0f
        cycle < 0.58f -> ramp(cycle, 0.56f, 0.58f)
        cycle < 0.66f -> 1f
        else -> 1f - ramp(cycle, 0.66f, 1f)
    }
    val txtPulse = tri(cycle, 0.62f, 0.67f, 0.72f)
    val tapL = 4f * maxOf(
        tri(cycle, 0.66f, 0.68f, 0.70f),
        tri(cycle, 0.70f, 0.72f, 0.74f),
        tri(cycle, 0.74f, 0.76f, 0.78f)
    )
    val tapR = 4f * maxOf(
        tri(cycle, 0.68f, 0.70f, 0.72f),
        tri(cycle, 0.72f, 0.74f, 0.76f),
        tri(cycle, 0.76f, 0.78f, 0.80f)
    )
    val w1 = (0.25f + 0.75f * (ramp(cycle, 0.08f, 0.10f) - ramp(cycle, 0.60f, 0.62f))).coerceIn(0.25f, 1f)
    val w2 = (0.25f + 0.75f * (ramp(cycle, 0.22f, 0.25f) - ramp(cycle, 0.60f, 0.62f))).coerceIn(0.25f, 1f)
    val w3 = (0.25f + 0.75f * (ramp(cycle, 0.38f, 0.41f) - ramp(cycle, 0.60f, 0.62f))).coerceIn(0.25f, 1f)
    val xbT1 = tri(cycle, 0.60f, 0.66f, 0.70f)
    val xbT2 = tri(cycle, 0.68f, 0.70f, 0.74f)
    val xbScale = 1f + 0.3f * xbT1 + 0.1f * xbT2
    val xbRot = -12f * xbT1 + 8f * xbT2
    val exScale = 1f + 0.25f * tri(cycle, 0.60f, 0.68f, 0.76f)
    val flipR = ramp(cycle, 0.85f, 1f)
    val flip = 180f * (flipR * flipR * (3f - 2f * flipR))
    val sandTopScale = 1f - ramp(cycle, 0f, 0.85f)
    val sandBotScale = ramp(cycle, 0f, 0.85f)
    val streamAlpha = if (cycle < 0.84f) 1f else 0f
    val minuteRot = 360f * cycle

    Canvas(modifier = modifier.aspectRatio(1f)) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            val pop = 0.25f + 0.75f * enter.value
            scale(pop, pivot = Offset(200f, 200f)) {
                rotate(-8f * (1f - enter.value), pivot = Offset(200f, 200f)) {
                    drawTimeoutCat(
                        sh = shapes, text = text,
                        nodY = nodY, nodR = nodR, droop = droop, blink = blink, ear = ear,
                        pawBob = pawBob, browLift = browLift, txtPulse = txtPulse,
                        tapL = tapL, tapR = tapR, w1 = w1, w2 = w2, w3 = w3,
                        xbScale = xbScale, xbRot = xbRot, exScale = exScale,
                        flip = flip, sandTopScale = sandTopScale, sandBotScale = sandBotScale,
                        streamAlpha = streamAlpha, minuteRot = minuteRot
                    )
                }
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

private fun DrawScope.drawSleepyEye(
    cx: Float, clip: Path, lid: Path, lidLine: Path, blink: Float
) {
    scale(1f, blink, pivot = Offset(cx, 187f)) {
        drawCircle(Color.White, 28f, Offset(cx, 187f))
        drawCircle(Dark, 28f, Offset(cx, 187f), style = Stroke(3f))
        // pupil menatap ke bawah (mengantuk)
        drawCircle(Dark, 18f, Offset(cx, 195f))
        drawCircle(Color.White, 4f, Offset(cx - 6f, 194f))
        // kelopak turun menutupi bagian atas mata
        clipPath(clip) {
            drawPath(lid, Fur)
            line(lidLine, 3f)
        }
    }
}

private fun DrawScope.drawBang(cx: Float, s: Float) {
    scale(s, pivot = Offset(cx, 348f)) {
        drawCircle(Dark, 7f, Offset(cx, 348f))
        drawRoundRect(Wood, Offset(cx - 0.9f, 343.6f), Size(1.8f, 3.6f), CornerRadius(0.9f, 0.9f))
        drawCircle(Wood, 1.1f, Offset(cx, 350f))
    }
}

private fun DrawScope.drawTimeoutCat(
    sh: TimeoutShapes, text: TimeoutTextAssets,
    nodY: Float, nodR: Float, droop: Float, blink: Float, ear: Float,
    pawBob: Float, browLift: Float, txtPulse: Float,
    tapL: Float, tapR: Float, w1: Float, w2: Float, w3: Float,
    xbScale: Float, xbRot: Float, exScale: Float,
    flip: Float, sandTopScale: Float, sandBotScale: Float,
    streamAlpha: Float, minuteRot: Float
) {
    val c = Offset(200f, 200f)

    // cincin
    drawCircle(Dark, 193f, c)
    drawCircle(Amber, 190.3f, c)
    drawCircle(Dark, 183.6f, c)
    drawCircle(Paper, 181.4f, c)

    // tulisan CONNECTION TIMEOUT (berdenyut saat kaget)
    scale(1f + 0.06f * txtPulse, pivot = Offset(200f, 55f)) {
        drawIntoCanvas { canvas ->
            // 150 * 110 derajat dalam radian / 2 = pusat busur
            canvas.nativeCanvas.drawTextOnPath(text.label, text.arc, 144f, 0f, text.paint)
        }
    }

    // kepala (makin menunduk mengantuk, lalu tersentak)
    translate(0f, nodY) {
        rotate(nodR, pivot = Offset(200f, 290f)) {
            fillStroke(sh.head, Fur, 3.5f)
            rotate(ear, pivot = Offset(93f, 148f)) { drawPath(sh.earL, EarIn) }
            rotate(-ear, pivot = Offset(307f, 148f)) { drawPath(sh.earR, EarIn) }
            line(sh.earLines, 2.5f)

            drawOval(Patch, Offset(93f, 162f), Size(76f, 60f))
            drawOval(Patch, Offset(233f, 162f), Size(76f, 60f))
            drawOval(Muzzle, Offset(148f, 232f), Size(104f, 60f))

            drawPath(sh.stripes, Dark)
            drawPath(sh.stripes, Dark, style = Stroke(1.5f, join = StrokeJoin.Round))
            line(sh.stripeLines, 2.5f)

            // alis sedih (naik saat kaget)
            translate(0f, -4f * browLift) { line(sh.brows, 7f) }

            // mata mengantuk: kelopak menekan dari atas
            scale(1f, droop, pivot = Offset(200f, 215f)) {
                drawSleepyEye(147f, sh.eyeClipL, sh.lidL, sh.lidLineL, blink)
                drawSleepyEye(255f, sh.eyeClipR, sh.lidR, sh.lidLineR, blink)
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

    // jam pasir (berputar di akhir siklus)
    rotate(flip, pivot = Offset(151.5f, 335f)) {
        scale(1f, sandTopScale, pivot = Offset(151.5f, 329f)) { drawPath(sh.sandTop, Dark) }
        scale(1f, sandBotScale, pivot = Offset(151.5f, 350f)) { drawPath(sh.sandBot, Dark) }
        drawLine(
            Dark, Offset(151.5f, 329f), Offset(151.5f, 341f),
            strokeWidth = 1.6f, cap = StrokeCap.Round, alpha = streamAlpha
        )
        line(sh.hourFrame, 2.8f)
        drawRoundRect(Dark, Offset(137.5f, 316f), Size(27f, 3.5f), CornerRadius(1.7f, 1.7f))
        drawRoundRect(Dark, Offset(137.5f, 350.5f), Size(27f, 3.5f), CornerRadius(1.7f, 1.7f))
    }

    // wifi mencoba menyambung (busur menyala bergantian) lalu gagal
    rotate(-15f, pivot = Offset(198f, 336f)) {
        drawPath(sh.wifi1, Dark, alpha = w1, style = Stroke(8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(sh.wifi2, Dark, alpha = w2, style = Stroke(8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(sh.wifi3, Dark, alpha = w3, style = Stroke(8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Dark, 3.5f, Offset(198f, 336f))
    }
    // lencana X (bergetar saat gagal)
    scale(xbScale, pivot = Offset(226f, 308f)) {
        rotate(xbRot, pivot = Offset(226f, 308f)) {
            drawCircle(Wood, 10.5f, Offset(226f, 308f))
            drawCircle(Dark, 10.5f, Offset(226f, 308f), style = Stroke(3.5f))
            drawLine(Dark, Offset(222f, 304f), Offset(230f, 312f), strokeWidth = 3.4f, cap = StrokeCap.Round)
            drawLine(Dark, Offset(230f, 304f), Offset(222f, 312f), strokeWidth = 3.4f, cap = StrokeCap.Round)
        }
    }
    drawBang(200f, exScale)

    // jam (jarum menit berputar penuh per siklus)
    line(sh.clockFace, 4.5f)
    drawLine(Dark, Offset(252.5f, 334f), Offset(258.5f, 339.5f), strokeWidth = 3f, cap = StrokeCap.Round)
    rotate(minuteRot, pivot = Offset(252.5f, 334f)) {
        drawLine(Dark, Offset(252.5f, 334f), Offset(252.5f, 322f), strokeWidth = 3f, cap = StrokeCap.Round)
    }
    drawBang(266f, exScale)

    // kaki depan (napas pelan + mengetuk tidak sabar)
    translate(0f, pawBob + tapL) {
        drawOval(Fur, Offset(67f, 246f), Size(92f, 68f))
        drawOval(Dark, Offset(67f, 246f), Size(92f, 68f), style = Stroke(3.5f))
        line(sh.toesL, 3f)
    }
    translate(0f, (3f - pawBob) + tapR) {
        drawOval(Fur, Offset(241f, 246f), Size(92f, 68f))
        drawOval(Dark, Offset(241f, 246f), Size(92f, 68f), style = Stroke(3.5f))
        line(sh.toesR, 3f)
    }
}
