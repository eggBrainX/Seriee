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
private val KeyHole = Color(0xFFF0C892)
private val TearFill = Color(0xFF8FD3F4)
private val TearEdge = Color(0xFF5BAFD6)

// ---------- Bentuk (path SVG, koordinat 400x400) ----------
private fun String.toPath(): Path = PathParser().parsePathString(this).toPath()

private class LockedShapes {
    val head = "M75,256 C63,230 62,195 68,160 L40,102 C32,92 33,80 44,75 C70,70 105,78 130,89 C158,70 242,68 270,87 C296,78 330,70 356,75 C367,80 368,92 360,102 L332,160 C338,195 337,230 327,258 L322,300 L80,300 Z".toPath()
    val earL = "M54,90 C80,92 110,98 131,104 C112,118 100,135 93,148 C70,130 58,110 54,90 Z".toPath()
    val earR = "M346,90 C320,92 290,98 269,104 C288,118 300,135 307,148 C330,130 342,110 346,90 Z".toPath()
    val earLines = "M131,100 C115,112 105,127 98,143 M269,100 C285,112 295,127 302,143".toPath()
    val stripes = "M188,81 Q200,79 212,81 L201,141 Z M170,83 C179,94 181,108 180,118 C174,126 168,126 164,124 C166,108 168,95 170,83 Z M230,83 C221,94 219,108 220,118 C226,126 232,126 236,124 C234,108 232,95 230,83 Z M66,191 C80,186 98,183 110,182 C97,196 80,209 66,215 Z M334,191 C320,186 302,183 290,182 C303,196 320,209 334,215 Z M68,236 L108,218 C98,232 82,244 68,251 Z M332,236 L292,218 C302,232 318,244 332,251 Z".toPath()
    val stripeLines = "M177,119 C186,133 189,150 191,166 M223,119 C214,133 211,150 209,166".toPath()
    val brows = "M144,151 C152,143 160,140 166,139 M234,139 C240,140 248,143 256,151".toPath()
    val nose = "M183,224 C183,215 192,217 202,217 C212,217 221,215 221,224 C221,232 211,236 207,240 C206,245 202,247 198,246 C195,244 195,241 195,239 C190,236 183,232 183,224 Z".toPath()
    val mouth = "M202,247 L202,254 M178,264 C186,255 196,253 202,254 C208,253 218,255 224,264".toPath()
    val whiskers = "M52,223 C100,216 150,222 185,232 M60,251 C90,244 110,240 130,236 M138,238 L176,240 M348,223 C300,216 250,222 215,232 M340,251 C310,244 290,240 270,236 M262,238 L224,240".toPath()
    val toesL = "M93,279 C94,291 97,300 100,307 M129,277 C133,290 131,300 127,307".toPath()
    val toesR = "M307,279 C306,291 303,300 300,307 M271,277 C267,290 269,300 273,307".toPath()
    val grain = "M175,301 L240,303 M118,335 L165,336 M240,352 L300,352 M110,368 L175,369 M270,372 L330,370".toPath()
    val shackle = "M184,325 L184,311 C184,293 217,293 217,311 L217,325".toPath()
    val keyhole = "M198,338 L203,338 L204.5,351 L196,351 Z".toPath()
    val links = "M229.9,331.2 L228.8,331.6 L227.4,331.5 L225.9,330.8 L224.4,329.6 L223.2,328.1 L222.2,326.4 L221.6,324.6 L221.5,322.9 L221.9,321.6 L222.7,320.7 L223.9,320.3 L225.2,320.4 L226.7,321.1 L228.2,322.3 L229.4,323.8 L230.4,325.6 L231.0,327.3 L231.1,329.0 L230.7,330.3 Z M239.1,336.0 L238.5,336.6 L237.5,336.8 L236.2,336.8 L234.7,336.5 L233.3,335.8 L231.9,335.0 L230.8,334.0 L230.0,332.9 L229.7,331.9 L229.9,331.1 L230.5,330.5 L231.5,330.2 L232.8,330.2 L234.2,330.6 L235.7,331.2 L237.1,332.1 L238.2,333.1 L238.9,334.1 L239.2,335.1 Z M250.8,335.7 L250.5,336.9 L249.6,338.0 L248.2,338.9 L246.4,339.4 L244.4,339.6 L242.5,339.5 L240.7,338.9 L239.2,338.1 L238.3,337.1 L238.0,335.9 L238.3,334.7 L239.2,333.7 L240.6,332.8 L242.4,332.2 L244.3,332.0 L246.3,332.2 L248.1,332.7 L249.5,333.5 L250.5,334.6 Z M260.3,331.6 L260.3,332.5 L259.9,333.4 L259.0,334.4 L257.8,335.2 L256.4,335.9 L254.8,336.4 L253.3,336.6 L252.1,336.4 L251.1,336.0 L250.6,335.4 L250.5,334.5 L251.0,333.6 L251.8,332.6 L253.0,331.8 L254.5,331.1 L256.0,330.6 L257.5,330.4 L258.8,330.6 L259.8,331.0 Z M272.3,323.6 L272.7,324.7 L272.5,326.1 L271.9,327.6 L270.7,329.1 L269.2,330.3 L267.4,331.3 L265.7,331.9 L264.0,332.0 L262.7,331.6 L261.7,330.8 L261.3,329.7 L261.5,328.3 L262.2,326.8 L263.3,325.4 L264.9,324.1 L266.6,323.1 L268.4,322.5 L270.0,322.4 L271.4,322.8 Z M282.2,314.0 L282.6,314.8 L282.6,315.8 L282.2,317.0 L281.4,318.3 L280.3,319.5 L279.1,320.5 L277.8,321.3 L276.6,321.7 L275.5,321.7 L274.8,321.3 L274.4,320.5 L274.4,319.5 L274.9,318.3 L275.6,317.0 L276.7,315.8 L277.9,314.7 L279.2,314.0 L280.5,313.6 L281.5,313.6 Z".toPath()
    val tear = "M138,208 C134,214 133,218 138,221 C143,218 142,214 138,208 Z".toPath()
    val disc = Path().apply { addOval(Rect(Offset(200f, 200f), 181.4f)) }
}

private class LockedTextAssets(val label: String) {
    val paint = NativePaint().apply {
        isAntiAlias = true
        color = Dark.toArgb()
        style = NativePaint.Style.FILL_AND_STROKE
        strokeWidth = 1.2f
        strokeJoin = NativePaint.Join.ROUND
        typeface = Typeface.DEFAULT_BOLD
        textSize = 34f
        letterSpacing = 0.05f
        textAlign = NativePaint.Align.CENTER
        // Localized labels wider than the original "LOCKED" are squeezed
        // to the same arc width; the English label is unchanged (scale 1).
        textScaleX = (measureText("LOCKED") / measureText(label)).coerceAtMost(1f)
    }
    // busur teks: radius 132 di sekitar (200,200), dari 215 derajat sapuan 110 derajat
    val arc = AndroidPath().apply { addArc(RectF(68f, 68f, 332f, 332f), 215f, 110f) }
}

/**
 * Animasi "aplikasi terkunci": kucing sedih yang meronta menarik rantai,
 * gembok bergetar, tulisan LOCKED berdenyut, dan air mata menetes.
 * Muncul dengan efek memantul saat pertama tampil.
 */
@Composable
fun LockedCat(modifier: Modifier = Modifier) {
    val shapes = remember { LockedShapes() }
    val label = stringResource(R.string.cat_locked)
    val text = remember(label) { LockedTextAssets(label) }
    if (LocalReduceMotion.current) {
        Canvas(modifier = modifier.aspectRatio(1f)) {
            val s = size.minDimension / 400f
            scale(s, s, pivot = Offset.Zero) {
                drawLockedCat(
                    sh = shapes, text = text, bob = 0f, tilt = 0f, blink = 1f,
                    lookX = 0f, lookY = 0f, ear = 0f, shake = 0f, pull = 0f,
                    tearT = 0f, tearAlpha = 0f
                )
            }
        }
        return
    }
    val t = rememberInfiniteTransition(label = "locked")

    // satu siklus 3,5 detik: air mata -> meronta -> diam
    val cycle by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(3500, easing = LinearEasing)), label = "cycle"
    )
    val bob by t.animateFloat(
        0f, 3f, infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob"
    )
    val tilt by t.animateFloat(
        -1f, 1f, infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "tilt"
    )
    val blink by t.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 3500
            1f at 0
            1f at 3150
            0.06f at 3260
            1f at 3370
        }), label = "blink"
    )
    val lookX by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            0f at 0
            1f at 1250
            1f at 2250
            -3f at 3250
            -3f at 4000
            0f at 5000
        }), label = "lookX"
    )
    val lookY by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            0f at 0
            4f at 1250
            4f at 2250
            1f at 3250
            1f at 4000
            0f at 5000
        }), label = "lookY"
    )
    val ear by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 3500
            0f at 0
            0f at 2800
            -2.5f at 2975
            2f at 3185
            0f at 3300
        }), label = "ear"
    )

    // efek masuk (memantul)
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }

    // fase meronta: cycle 0.62 .. 0.78
    val tugT = ((cycle - 0.62f) / 0.16f).coerceIn(0f, 1f)
    val shake = sin(tugT * 2f * PI.toFloat() * 2.5f) * 8f * (1f - tugT)
    val pull = sin(tugT * PI.toFloat())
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
            val pop = 0.25f + 0.75f * enter.value
            scale(pop, pivot = Offset(200f, 200f)) {
                drawLockedCat(
                    sh = shapes, text = text,
                    bob = bob, tilt = tilt, blink = blink, lookX = lookX, lookY = lookY, ear = ear,
                    shake = shake, pull = pull, tearT = tearT, tearAlpha = tearAlpha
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

private fun DrawScope.drawLockedCat(
    sh: LockedShapes, text: LockedTextAssets,
    bob: Float, tilt: Float, blink: Float, lookX: Float, lookY: Float, ear: Float,
    shake: Float, pull: Float, tearT: Float, tearAlpha: Float
) {
    val c = Offset(200f, 200f)

    // cincin
    drawCircle(Dark, 193f, c)
    drawCircle(Amber, 190.3f, c)
    drawCircle(Dark, 183.6f, c)
    drawCircle(Paper, 181.4f, c)

    // tulisan LOCKED (berdenyut saat meronta)
    scale(1f + 0.06f * pull, pivot = Offset(200f, 70f)) {
        drawIntoCanvas { canvas ->
            // 132 * 110 derajat dalam radian / 2 = pusat busur
            canvas.nativeCanvas.drawTextOnPath(text.label, text.arc, 126.7f, 0f, text.paint)
        }
    }

    // kepala (menunduk pelan)
    translate(0f, bob) {
        rotate(tilt, pivot = Offset(200f, 290f)) {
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

            // alis sedih (naik saat meronta)
            translate(0f, -3f * pull) { line(sh.brows, 6f) }

            // mata: kedip + melirik
            for (ex in floatArrayOf(147f, 256f)) {
                scale(1f, blink, pivot = Offset(ex, 192f)) {
                    drawCircle(Color.White, 29f, Offset(ex, 192f))
                    drawCircle(Dark, 29f, Offset(ex, 192f), style = Stroke(3f))
                    val pc = Offset(ex + lookX, 193f + lookY)
                    drawCircle(Dark, 18f, pc)
                    drawCircle(Color.White, 5.5f, Offset(pc.x - 5f, pc.y - 7f))
                }
            }

            // air mata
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

    // rantai (ujungnya di kaki kanan) + gembok
    rotate(shake * 0.3f, pivot = Offset(283f, 313f)) { line(sh.links, 2.6f) }
    rotate(shake, pivot = Offset(200f, 340f)) {
        drawPath(sh.shackle, Dark, style = Stroke(7f))
        drawRoundRect(Dark, Offset(174f, 322f), Size(53f, 39f), CornerRadius(7f, 7f))
        drawCircle(KeyHole, 5.8f, Offset(200.5f, 336.5f))
        drawPath(sh.keyhole, KeyHole)
    }

    // kaki depan (kanan menarik rantai)
    drawOval(Fur, Offset(67f, 246f), Size(92f, 68f))
    drawOval(Dark, Offset(67f, 246f), Size(92f, 68f), style = Stroke(3.5f))
    line(sh.toesL, 3f)
    translate(5f * pull, -3f * pull) {
        drawOval(Fur, Offset(241f, 246f), Size(92f, 68f))
        drawOval(Dark, Offset(241f, 246f), Size(92f, 68f), style = Stroke(3.5f))
        line(sh.toesR, 3f)
    }
}
