package com.seriee.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The user's custom background picture with its readability scrim. Draws
 * nothing when no image is configured or the file can no longer be read, so the
 * solid/gradient background underneath simply shows through.
 *
 * The blur is baked into the bitmap once (see [blurBackdropBitmap]) instead
 * of a full-screen `Modifier.blur` render effect: the photo is static, so
 * re-running a GPU blur over the whole screen on every frame that touches
 * the backdrop was pure waste. The previous bitmap stays on screen while a
 * new blur value is computed, so dragging the Theme Studio slider never
 * flashes the photo away.
 */
@Composable
fun ThemeBackdropImage(modifier: Modifier = Modifier) {
    val backdrop = LocalThemeBackdrop.current ?: return
    val p = LocalPalette.current
    // Quantised so slider drags reuse cache entries instead of minting a
    // new blurred bitmap per fractional dp.
    val blurDp = backdrop.blurDp.roundToInt().toFloat()
    // Keyed by path: picking a different photo drops the old bitmap
    // immediately, so a missing/corrupt new file can never leave the
    // previous photo on screen under the new setting (hunt7 P4).
    // A blur-only change keeps the current bitmap until the re-blur
    // lands, so dragging the slider never flashes the photo away.
    var bitmap by remember(backdrop.path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(backdrop.path, blurDp) {
        // Brief debounce: a slider drag settles before we pay for a blur.
        delay(120)
        val loaded = withContext(Dispatchers.IO) {
            runCatching { loadBackdropBitmap(backdrop.path, blurDp) }.getOrNull()
        }
        // Assign even on failure: a file that vanished or went corrupt
        // clears the backdrop back to the theme background instead of
        // showing a stale photo the settings no longer point at.
        bitmap = loaded
    }
    val image = bitmap ?: return

    Box(modifier.fillMaxSize().clipToBounds()) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // Dark themes get a black scrim, light themes a white one, so the
        // text colours chosen for the theme stay legible on any photo.
        Box(
            Modifier
                .fillMaxSize()
                .background((if (p.isLight) Color.White else Color.Black).copy(alpha = backdrop.dim))
        )
    }
}

/**
 * Single-entry cache for the decoded (+ pre-blurred) backdrop. Keyed by
 * path, blur amount and the file's length/mtime, so picking a new photo,
 * moving the blur slider, or the file changing under the same path all
 * invalidate it. One entry is enough: only one backdrop is ever active,
 * and holding several full-screen bitmaps would cost more memory than
 * re-decoding on the rare switch back.
 */
private object BackdropBitmapCache {
    private var key: String? = null
    private var bitmap: ImageBitmap? = null

    @Synchronized
    fun get(path: String, blurDp: Float): ImageBitmap? {
        val file = File(path)
        val candidate = "$path|$blurDp|${file.length()}|${file.lastModified()}"
        if (candidate == key) return bitmap
        val decoded = decodeBackdropBitmap(path) ?: return null
        val result = if (blurDp > 0.5f) {
            blurBackdropBitmap(decoded, blurDp).asImageBitmap()
        } else {
            decoded.asImageBitmap()
        }
        key = candidate
        bitmap = result
        return result
    }
}

internal fun loadBackdropBitmap(path: String, blurDp: Float): ImageBitmap? =
    BackdropBitmapCache.get(path, blurDp)

/**
 * Longest edge the backdrop is decoded at. It fills the screen behind a
 * scrim (and often a blur), so decoding past the largest phone screens only
 * wastes memory — the same bounds-first idea as the poster downscale, with
 * an edge sized for a full-screen image instead of a grid tile.
 */
internal const val MAX_BACKDROP_EDGE = 2048

/** Power-of-two sample size that keeps the longest edge near [MAX_BACKDROP_EDGE]. */
internal fun backdropSampleSize(width: Int, height: Int): Int {
    val longest = maxOf(width, height)
    var sample = 1
    while (longest / (sample * 2) >= MAX_BACKDROP_EDGE) sample *= 2
    return sample
}

/**
 * Decodes [path] with bounds: a first pass reads only the dimensions, then
 * the real decode is sampled down via [backdropSampleSize], so a very large
 * image file can no longer be decoded at full size into memory. EXIF
 * orientation is baked in before any blur, so the blur never smears a
 * sideways photo into the wrong axis.
 */
internal fun decodeBackdropBitmap(path: String): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = backdropSampleSize(bounds.outWidth, bounds.outHeight)
    }
    val decoded = BitmapFactory.decodeFile(path, options) ?: return null
    return applyBackdropExifOrientation(path, decoded)
}

/**
 * Longest edge of the downscaled copy a blur of [blurDp] is computed on.
 * Downscaling is itself most of the blur — the small bitmap is stretched
 * back over the screen with filtering when drawn — so stronger blur
 * simply decodes smaller. Pure and unit-tested.
 */
internal fun backdropBlurEdge(longestEdge: Int, blurDp: Float): Int {
    if (blurDp <= 0.5f) return longestEdge
    val divisor = 1f + blurDp * 0.9f
    return max(32, (longestEdge / divisor).roundToInt())
}

/** Box-blur radius (in downscaled pixels) for a blur of [blurDp]. */
internal fun backdropBlurRadius(blurDp: Float): Int =
    if (blurDp <= 0.5f) 0 else min(6, max(1, (blurDp / 4f).roundToInt()))

/**
 * Pre-blurs [source] once: downscale to [backdropBlurEdge], then two
 * separable box-blur passes with edge clamping (no transparent fringe,
 * unlike the old unbounded render-effect blur). The result is drawn
 * full-screen with filtering, which completes the softening. Works on
 * every API level — the old `Modifier.blur` path silently did nothing
 * below API 31.
 */
internal fun blurBackdropBitmap(source: Bitmap, blurDp: Float): Bitmap {
    val longest = max(source.width, source.height)
    val edge = backdropBlurEdge(longest, blurDp)
    val scale = edge.toFloat() / longest
    val width = max(1, (source.width * scale).roundToInt())
    val height = max(1, (source.height * scale).roundToInt())
    val small = if (width == source.width && height == source.height) {
        source.copy(Bitmap.Config.ARGB_8888, true)
    } else {
        Bitmap.createScaledBitmap(source, width, height, true)
    }
    val radius = backdropBlurRadius(blurDp)
    if (radius <= 0) return small
    val pixels = IntArray(width * height)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    val blurred = boxBlurPixels(pixels, width, height, radius, passes = 2)
    small.setPixels(blurred, 0, width, 0, 0, width, height)
    return small
}

/**
 * Separable box blur over ARGB [pixels] with edge clamping. Pure Kotlin
 * on an [IntArray] so it is unit-testable without Android graphics.
 */
internal fun boxBlurPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    passes: Int
): IntArray {
    if (radius <= 0 || width <= 0 || height <= 0) return pixels.copyOf()
    var current = pixels
    repeat(passes) {
        current = boxBlurPass(current, width, height, radius, horizontal = true)
        current = boxBlurPass(current, width, height, radius, horizontal = false)
    }
    return current
}

private fun boxBlurPass(
    pixels: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean
): IntArray {
    val out = IntArray(pixels.size)
    val window = radius * 2 + 1
    for (y in 0 until height) {
        for (x in 0 until width) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val sx = if (horizontal) (x + i).coerceIn(0, width - 1) else x
                val sy = if (horizontal) y else (y + i).coerceIn(0, height - 1)
                val px = pixels[sy * width + sx]
                a += px ushr 24 and 0xFF
                r += px ushr 16 and 0xFF
                g += px ushr 8 and 0xFF
                b += px and 0xFF
            }
            out[y * width + x] =
                (a / window shl 24) or (r / window shl 16) or (g / window shl 8) or (b / window)
        }
    }
    return out
}

/**
 * Bakes the EXIF orientation into the pixels, like PosterStore does for
 * posters: BitmapFactory ignores the tag, so a portrait camera photo
 * would otherwise appear sideways as the backdrop. Returns [bitmap]
 * itself when the tag is absent or normal.
 */
internal fun applyBackdropExifOrientation(path: String, bitmap: Bitmap): Bitmap {
    val orientation = runCatching {
        ExifInterface(path).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    return applyBackdropOrientation(bitmap, orientation)
}

/**
 * Bakes an EXIF [orientation] value into [bitmap]'s pixels. Shared by the
 * render path (file on disk) and the import path (orientation read from
 * the picked stream before re-encoding strips the tag).
 */
internal fun applyBackdropOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
        else -> return bitmap
    }
    return runCatching {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }.getOrDefault(bitmap)
}
