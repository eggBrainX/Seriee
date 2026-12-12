package com.seriee.app.ui.lens

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * Compose-native port of the lens pipeline from QWEA0/Liquid-Glass-Android (MIT).
 * Requires Compose UI >= 1.7 (GraphicsLayer; Seriee's BOM 2024.09.00 is fine) and API 33+.
 * Below API 33, callers must keep using the existing translucent fallback.
 */

val LensSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Holds the recorded background that every lens samples from. */
@Stable
class LensBackdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
    internal var size by mutableStateOf(IntSize.Zero)
}

@Composable
fun rememberLensBackdrop(): LensBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LensBackdrop(layer) }
}

/** Provided near the root; `null` (default) means "no lens available, use fallback". */
val LocalLensBackdrop = compositionLocalOf<LensBackdrop?> { null }

/**
 * Mark the full-screen background as the lens source. Lenses must NOT be descendants of this
 * node (they would sample themselves), so apply it to SerieeBackground, not to the whole screen.
 */
fun Modifier.lensBackdropSource(backdrop: LensBackdrop): Modifier = this
    .onGloballyPositioned {
        backdrop.origin = it.positionInRoot()
        backdrop.size = it.size
    }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

enum class LensMaterial { Regular, Clear }

@Immutable
data class LensStyle(
    val material: LensMaterial = LensMaterial.Regular,
    val blur: Dp = 14.dp,
    val bevel: Dp = 22.dp,
    val refraction: Dp = 40.dp,
    val dispersion: Float = 0.10f,
    val falloff: Float = 2f,
    val specular: Float = 0.85f,
    val saturation: Float = 1.4f,
    /** Body colour; alpha = strength. Color.Unspecified disables it. */
    val bodyTint: Color = Color.Unspecified,
    /** Light direction (x right, y down). 0.866/0.5 is the library default. */
    val light: Offset = Offset(0.6f, 0.8f)
) {
    companion object {
        val Card = LensStyle()
        val Bar = LensStyle(blur = 18.dp, bevel = 18.dp, refraction = 28.dp)
        val Chip = LensStyle(blur = 8.dp, bevel = 10.dp, refraction = 14.dp, specular = 0.7f)
        val Clear = LensStyle(material = LensMaterial.Clear)
    }
}

/**
 * Real SDF lens glass. [fallback] runs when the lens cannot be used at all
 * (API < 33). When the lens is available but cannot sample right now —
 * backdrop not laid out yet, or a non-rounded Outline.Generic shape the SDF
 * cannot describe — [fallbackSurface] is painted in the draw phase instead,
 * so the surface never renders transparent.
 */
fun Modifier.liquidLens(
    backdrop: LensBackdrop,
    shape: Shape,
    style: LensStyle = LensStyle.Card,
    fallbackSurface: Color = Color.Unspecified,
    fallback: Modifier.() -> Modifier = { this }
): Modifier {
    if (!LensSupported) return fallback()
    return composed {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val lensLayer = rememberGraphicsLayer()
        // Plain holder, not snapshot state: the coordinates are only read
        // in the draw phase, and during a scroll the node redraws anyway.
        // A state write per layout pass would invalidate draw scopes on
        // every scroll frame for no benefit.
        val glassCoords = remember { LensCoordsHolder() }
        val runtime = remember { LensRuntime() }

        this
            .onGloballyPositioned { glassCoords.coords = it }
            .drawWithContent {
                val outline = shape.createOutline(size, layoutDirection, this)
                val radii = outline.cornerRadii(size)
                val bSize = backdrop.size
                if (radii == null || bSize == IntSize.Zero || size.width <= 0f || size.height <= 0f) {
                    if (fallbackSurface != Color.Unspecified) {
                        drawFallbackSurface(outline, fallbackSurface)
                    }
                    drawContent(); return@drawWithContent
                }
                // Resolve the position in the draw phase so ancestor
                // graphics-layer transforms (press scale, entrance rise)
                // are reflected whenever this node redraws, instead of the
                // stale layout position captured at placement time.
                val glassPos = glassCoords.coords?.localToRoot(Offset.Zero) ?: Offset.Zero

                val w = size.width
                val h = size.height
                val minDim = min(w, h)
                val dp = density.density

                // adaptive scaling (same rules as LiquidGlassView): small controls get a thinner lens
                val refPx = 110f * dp
                val refractCap = 0.7f * minDim * min(1f, minDim / refPx)
                val bevel = min(style.bevel.toPx(), minDim * 0.3f).coerceAtLeast(2f)
                val refract = min(style.refraction.toPx(), refractCap)
                val rimBand = min(6f, minDim * 0.05f).coerceAtLeast(2f)

                val clear = style.material == LensMaterial.Clear
                val blurPx = style.blur.toPx() * (if (clear) 0.35f else 1f)
                val margin = ceil(blurPx * 2f).toInt() + 2
                val recW = (w + 2 * margin).toInt()
                val recH = (h + 2 * margin).toInt()

                // Glass position relative to the recorded backdrop. The
                // sample bounds move with the surface while scrolling, so
                // they are passed as per-draw shader uniforms only — they
                // must NOT be part of the effect key, or every scroll frame
                // recreates the RenderEffect chain.
                val off = glassPos - backdrop.origin
                val bounds = lensSampleBounds(
                    margin = margin, offX = off.x, offY = off.y,
                    recW = recW, recH = recH,
                    backdropW = bSize.width, backdropH = bSize.height
                )

                val key = LensKey(
                    w, h, margin, radii[0], radii[1], radii[2], radii[3],
                    bevel, refract, blurPx, rimBand, style, clear
                )
                lensLayer.renderEffect = runtime.effectFor(key, bounds)

                lensLayer.record(size = IntSize(recW, recH)) {
                    translate(margin - off.x, margin - off.y) { drawLayer(backdrop.layer) }
                }
                translate(-margin.toFloat(), -margin.toFloat()) { drawLayer(lensLayer) }

                drawContent()
            }
    }
}

/** Paints [color] clipped to [outline] — the translucent surface the lens
 * replaces, used when sampling is impossible this frame. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFallbackSurface(
    outline: Outline,
    color: Color
) {
    when (outline) {
        is Outline.Rectangle -> drawRect(color)
        is Outline.Rounded -> {
            val r = outline.roundRect
            drawRoundRect(
                color = color,
                topLeft = Offset(r.left, r.top),
                size = androidx.compose.ui.geometry.Size(r.width, r.height),
                cornerRadius = r.topLeftCornerRadius
            )
        }
        is Outline.Generic -> drawPath(outline.path, color)
    }
}

// ---------------------------------------------------------------------------- internals

private fun Outline.cornerRadii(size: androidx.compose.ui.geometry.Size): FloatArray? = when (this) {
    is Outline.Rectangle -> floatArrayOf(0f, 0f, 0f, 0f)
    is Outline.Rounded -> {
        val r = roundRect
        val cap = min(size.width, size.height) / 2f
        floatArrayOf(
            r.topLeftCornerRadius.x.coerceIn(0f, cap),
            r.topRightCornerRadius.x.coerceIn(0f, cap),
            r.bottomRightCornerRadius.x.coerceIn(0f, cap),
            r.bottomLeftCornerRadius.x.coerceIn(0f, cap)
        )
    }
    is Outline.Generic -> null
}

private class LensCoordsHolder {
    var coords: LayoutCoordinates? = null
}

/** Backdrop sample window in recorded-layer coordinates. Moves with the
 * surface during scroll; fed to the shader as uniforms per draw. */
internal data class LensSampleBounds(
    val loX: Float, val loY: Float, val hiX: Float, val hiY: Float
)

internal fun lensSampleBounds(
    margin: Int, offX: Float, offY: Float,
    recW: Int, recH: Int, backdropW: Int, backdropH: Int
): LensSampleBounds {
    val pl = margin - offX
    val pt = margin - offY
    val loX = max(1f, floor(max(1f, pl + 1f) / 4f) * 4f)
    val loY = max(1f, floor(max(1f, pt + 1f) / 4f) * 4f)
    val hiX = max(loX, min(recW - 1f, ceil(min(recW - 1f, pl + backdropW - 1f) / 4f) * 4f))
    val hiY = max(loY, min(recH - 1f, ceil(min(recH - 1f, pt + backdropH - 1f) / 4f) * 4f))
    return LensSampleBounds(loX, loY, hiX, hiY)
}

/**
 * Identity of a lens RenderEffect: geometry + style only. Position is
 * deliberately absent — scrolling must reuse the cached effect and only
 * update the sample-bounds uniforms.
 */
internal data class LensKey(
    val w: Float, val h: Float, val margin: Int,
    val radiusTl: Float, val radiusTr: Float,
    val radiusBr: Float, val radiusBl: Float,
    val bevel: Float, val refract: Float, val blurPx: Float, val rimBand: Float,
    val style: LensStyle, val clear: Boolean
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LensRuntime {
    private val shader = RuntimeShader(LIQUID_LENS_AGSL)
    private var lastKey: LensKey? = null
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null

    fun effectFor(
        k: LensKey,
        bounds: LensSampleBounds
    ): androidx.compose.ui.graphics.RenderEffect {
        // Sample bounds track the surface while scrolling: cheap uniform
        // writes on the live shader, no effect recreation.
        shader.setFloatUniform("sampleLo", bounds.loX, bounds.loY)
        shader.setFloatUniform("sampleHi", bounds.hiX, bounds.hiY)
        if (k == lastKey) effect?.let { return it }
        val s = k.style
        shader.setFloatUniform("margin", k.margin.toFloat())
        shader.setFloatUniform("viewSize", k.w, k.h)
        shader.setFloatUniform("radii", k.radiusTl, k.radiusTr, k.radiusBr, k.radiusBl)
        shader.setFloatUniform("bevel", k.bevel)
        shader.setFloatUniform("refractPx", k.refract)
        shader.setFloatUniform("falloff", s.falloff)
        shader.setFloatUniform("dispersion", s.dispersion)
        val len = kotlin.math.hypot(s.light.x, s.light.y).coerceAtLeast(1e-4f)
        shader.setFloatUniform("lightDir", s.light.x / len, s.light.y / len)
        shader.setFloatUniform("specStrength", s.specular * (if (k.clear) 1.2f else 1f))
        shader.setFloatUniform("rimBandMax", k.rimBand)
        // Clear: fixed 8% white tint + 16% dim, no adaptive flip. Regular: adaptive.
        shader.setFloatUniform("tintColor", 1f, 1f, 1f, if (k.clear) 0.08f else 0f)
        shader.setFloatUniform("adaptiveTint", if (k.clear) 0f else 1f)
        shader.setFloatUniform("dimAmount", if (k.clear) 0.16f else 0f)
        shader.setFloatUniform("satFactor", s.saturation)
        val bt = s.bodyTint
        if (bt == Color.Unspecified) shader.setFloatUniform("glassTint", 0f, 0f, 0f, 0f)
        else shader.setFloatUniform("glassTint", bt.red, bt.green, bt.blue, bt.alpha)

        val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
        val chained = if (k.blurPx > 0.01f) {
            RenderEffect.createChainEffect(
                lens, RenderEffect.createBlurEffect(k.blurPx, k.blurPx, Shader.TileMode.CLAMP)
            )
        } else lens
        return chained.asComposeRenderEffect().also { effect = it; lastKey = k }
    }
}
