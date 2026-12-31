package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.seriee.app.R
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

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
private val StarC = Color(0xFFBA9060)

// ---------- Bentuk (format path SVG, koordinat 400x400) ----------
private fun String.toPath(): Path = PathParser().parsePathString(this).toPath()

private class Shapes {
    val head = "M75,256 C63,230 62,190 70,152 C62,120 58,100 61,86 C62,50 70,28 84,26 C110,35 135,70 152,94 C180,82 220,82 248,94 C266,72 292,38 316,26 C335,28 342,60 343,85 C341,110 337,135 334,152 C342,185 342,225 327,258 L322,300 L80,300 Z".toPath()
    val earL = "M82,37 C105,50 125,78 135,94 L134,100 C118,115 98,135 89,148 C78,115 76,75 82,37 Z".toPath()
    val earR = "M318,37 C295,50 275,78 265,94 L266,100 C282,115 302,135 311,148 C322,115 324,75 318,37 Z".toPath()
    val earLines = "M136,98 C116,112 100,130 90,147 M264,98 C284,112 300,130 310,147".toPath()
    val stripes = "M188,81 Q200,79 212,81 L201,141 Z M170,83 C179,94 181,108 180,118 C174,126 168,126 164,124 C166,108 168,95 170,83 Z M230,83 C221,94 219,108 220,118 C226,126 232,126 236,124 C234,108 232,95 230,83 Z M66,191 C80,186 98,183 110,182 C97,196 80,209 66,215 Z M334,191 C320,186 302,183 290,182 C303,196 320,209 334,215 Z M68,236 L108,218 C98,232 82,244 68,251 Z M332,236 L292,218 C302,232 318,244 332,251 Z".toPath()
    val stripeLines = "M177,119 C186,133 189,150 191,166 M223,119 C214,133 211,150 209,166".toPath()
    val nose = "M183,224 C183,215 192,217 202,217 C212,217 221,215 221,224 C221,232 211,236 207,240 C206,245 202,247 198,246 C195,244 195,241 195,239 C190,236 183,232 183,224 Z".toPath()
    val mouth = "M202,247 L202,251 C199,262 190,265 182,263 C177,262 173,260 170,257 M202,251 C205,262 215,265 222,263 C228,262 232,260 234,257".toPath()
    val whiskers = "M52,223 C100,216 150,222 185,232 M60,251 C90,244 110,240 130,236 M138,238 L176,240 M348,223 C300,216 250,222 215,232 M340,251 C310,244 290,240 270,236 M262,238 L224,240".toPath()
    val toesL = "M93,279 C94,291 97,300 100,307 M129,277 C133,290 131,300 127,307".toPath()
    val toesR = "M307,279 C306,291 303,300 300,307 M271,277 C267,290 269,300 273,307".toPath()
    val grain = "M175,301 L240,303 M118,335 L165,336 M240,352 L300,352 M110,368 L175,369 M270,372 L330,370".toPath()
    val stars = listOf(
        "M45.0,171.5 L46.5,175.0 L50.2,175.3 L47.4,177.8 L48.2,181.4 L45.0,179.5 L41.8,181.4 L42.6,177.8 L39.8,175.3 L43.5,175.0 Z".toPath(), "M42.0,194.0 L44.1,199.1 L49.6,199.5 L45.4,203.1 L46.7,208.5 L42.0,205.6 L37.3,208.5 L38.6,203.1 L34.4,199.5 L39.9,199.1 Z".toPath(),
        "M356.0,171.5 L357.5,175.0 L361.2,175.3 L358.4,177.8 L359.2,181.4 L356.0,179.5 L352.8,181.4 L353.6,177.8 L350.8,175.3 L354.5,175.0 Z".toPath(), "M359.0,194.0 L361.1,199.1 L366.6,199.5 L362.4,203.1 L363.7,208.5 L359.0,205.6 L354.3,208.5 L355.6,203.1 L351.4,199.5 L356.9,199.1 Z".toPath()
    )
    val starPivots = listOf(Offset(45f, 177f), Offset(42f, 202f), Offset(356f, 177f), Offset(359f, 202f))
    val disc = Path().apply { addOval(Rect(Offset(200f, 200f), 181.4f)) }
}

/**
 * Logo tombol "+" berbentuk kucing. Animasi idle berjalan terus;
 * saat di-klik kaki menekan, tanda + berputar 90 derajat dengan efek memantul.
 */
@Composable
fun CatPlusButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    val shapes = remember { Shapes() }
    val addLabel = stringResource(R.string.nav_add_desc)
    if (LocalReduceMotion.current || !LocalAnimationsActive.current) {
        Canvas(
            modifier = modifier
                .aspectRatio(1f)
                .semantics(mergeDescendants = true) { contentDescription = addLabel }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
        ) {
            val s = size.minDimension / 400f
            scale(s, s, pivot = Offset.Zero) {
                drawCat(
                    sh = shapes, bob = 0f, tilt = 0f, blink = 1f, lookX = 0f, ear = 0f,
                    pawL = 0f, pawR = 3f, plusScale = 1f, plusRot = 0f, twinkle = 0.5f
                )
            }
        }
        return
    }
    val scope = rememberCoroutineScope()
    val t = rememberInfiniteTransition(label = "cat")

    val bob by t.animateFloat(
        0f, -3f,
        infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob"
    )
    val tilt by t.animateFloat(
        -1.5f, 1.5f,
        infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "tilt"
    )
    val idle by t.animateFloat(
        0f, 3f,
        infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "idle"
    )
    val blink by t.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 3500
            1f at 0
            1f at 3200
            0.06f at 3330
            1f at 3460
        }), label = "blink"
    )
    val lookX by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 5000
            0f at 0
            -4f at 1000
            -4f at 1750
            4f at 2750
            4f at 3500
            0f at 4500
        }), label = "lookX"
    )
    val ear by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 3600
            0f at 0
            0f at 2950
            -3f at 3100
            2f at 3300
            0f at 3450
        }), label = "ear"
    )
    val twinkle by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "twinkle"
    )

    // animasi saat diklik
    val press = remember { Animatable(0f) }
    val plusRot = remember { Animatable(0f) }

    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .semantics(mergeDescendants = true) { contentDescription = addLabel }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button
            ) {
                scope.launch {
                    press.snapTo(0f)
                    press.animateTo(1f, tween(90))
                    press.animateTo(0f, spring(Spring.DampingRatioMediumBouncy))
                }
                scope.launch {
                    plusRot.animateTo(
                        plusRot.value + 90f,
                        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)
                    )
                }
                onClick()
            }
    ) {
        val s = size.minDimension / 400f
        scale(s, s, pivot = Offset.Zero) {
            drawCat(
                sh = shapes, bob = bob, tilt = tilt, blink = blink, lookX = lookX, ear = ear,
                pawL = idle + 9f * press.value, pawR = (3f - idle) + 9f * press.value,
                plusScale = 1f + 0.15f * press.value,
                plusRot = plusRot.value, twinkle = twinkle
            )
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

private fun DrawScope.drawCat(
    sh: Shapes, bob: Float, tilt: Float, blink: Float, lookX: Float, ear: Float,
    pawL: Float, pawR: Float, plusScale: Float, plusRot: Float, twinkle: Float
) {
    val c = Offset(200f, 200f)

    // cincin
    drawCircle(Dark, 193f, c)
    drawCircle(Amber, 190.3f, c)
    drawCircle(Dark, 183.6f, c)
    drawCircle(Paper, 181.4f, c)

    // bintang berkelip (selang-seling)
    sh.stars.forEachIndexed { i, p ->
        val v = if (i % 2 == 0) twinkle else 1f - twinkle
        scale(0.8f + 0.4f * v, pivot = sh.starPivots[i]) {
            drawPath(p, StarC, alpha = 0.45f + 0.55f * v)
        }
    }

    // kepala
    translate(0f, bob) {
        rotate(tilt, pivot = Offset(200f, 290f)) {
            fillStroke(sh.head, Fur, 3.5f)
            rotate(ear, pivot = Offset(86f, 148f)) { drawPath(sh.earL, EarIn) }
            rotate(-ear, pivot = Offset(314f, 148f)) { drawPath(sh.earR, EarIn) }
            line(sh.earLines, 2.5f)

            drawOval(Patch, Offset(95f, 169f), Size(72f, 52f))
            drawOval(Patch, Offset(235f, 169f), Size(72f, 52f))
            drawOval(Muzzle, Offset(148f, 232f), Size(104f, 60f))

            drawPath(sh.stripes, Dark)
            drawPath(sh.stripes, Dark, style = Stroke(1.5f, join = StrokeJoin.Round))
            line(sh.stripeLines, 2.5f)
            drawOval(Dark, Offset(155f, 132f), Size(12f, 22f))
            drawOval(Dark, Offset(233f, 132f), Size(12f, 22f))

            // mata: kedip + melirik
            for (ex in floatArrayOf(146f, 255f)) {
                scale(1f, blink, pivot = Offset(ex, 189f)) {
                    drawCircle(Color.White, 28f, Offset(ex, 189f))
                    drawCircle(Dark, 28f, Offset(ex, 189f), style = Stroke(3f))
                    val pc = Offset(ex + lookX, 189f + lookX * -0.25f)
                    drawCircle(Dark, 21f, pc)
                    drawCircle(Color.White, 6.7f, Offset(pc.x - 9f, pc.y - 7f))
                }
            }

            fillStroke(sh.nose, NoseC, 3f)
            line(sh.mouth, 3.5f)
            rotate(tilt * 0.5f, pivot = Offset(200f, 240f)) { line(sh.whiskers, 2.5f) }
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

    // tombol plus
    val pc = Offset(200f, 329f)
    scale(plusScale, pivot = pc) {
        rotate(plusRot, pivot = pc) {
            drawRoundRect(Dark, Offset(191f, 298f), Size(18f, 62f), CornerRadius(9f, 9f))
            drawRoundRect(Dark, Offset(165f, 319.5f), Size(70f, 19f), CornerRadius(9.5f, 9.5f))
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
