package com.seriee.app.ui

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The user's custom background picture with its readability scrim. Draws
 * nothing when no image is configured or the file can no longer be read, so the
 * solid/gradient background underneath simply shows through.
 */
@Composable
fun ThemeBackdropImage(modifier: Modifier = Modifier) {
    val backdrop = LocalThemeBackdrop.current ?: return
    val p = LocalPalette.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, backdrop.path) {
        value = withContext(Dispatchers.IO) {
            runCatching { decodeBackdropBitmap(backdrop.path) }.getOrNull()
        }
    }
    val image = bitmap ?: return
    val blur = if (backdrop.blurDp > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(backdrop.blurDp.dp, BlurredEdgeTreatment.Unbounded)
    } else Modifier

    Box(modifier.fillMaxSize().clipToBounds()) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().then(blur)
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
 * image file can no longer be decoded at full size into memory.
 */
internal fun decodeBackdropBitmap(path: String): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = backdropSampleSize(bounds.outWidth, bounds.outHeight)
    }
    return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
}
