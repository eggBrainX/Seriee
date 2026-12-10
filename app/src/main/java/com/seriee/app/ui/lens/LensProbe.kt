package com.seriee.app.ui.lens

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp

/**
 * One-shot self-test of the real lens pipeline, run off the user's path on
 * first launch (and again after each app update, in case a driver or ROM
 * update changed the answer).
 *
 * Some old GPUs (e.g. the Galaxy Note 9's Mali on ported ROMs) return a
 * black texture from the recorded backdrop layer, which turns every Liquid
 * Glass surface solid black. Instead of guessing from GPU model strings,
 * this renders a miniature of the production scene — a bright backdrop run
 * through [liquidLens] with the Card style — captures it, and reads the
 * pixels back: bright means the lens works on this device, black means it
 * does not and callers must keep the classic translucent rendering.
 *
 * The scene is drawn under the app's own content (splash / first screen)
 * and leaves the composition as soon as [onResult] fires. Any failure to
 * even capture the test scene counts as "lens broken": a device that
 * cannot read a layer back is not one to trust with the lens.
 */
@Composable
fun LensSelfTest(onResult: (Boolean) -> Unit) {
    if (!LensSupported) {
        LaunchedEffect(Unit) { onResult(false) }
        return
    }
    val backdrop = rememberLensBackdrop()
    val capture = rememberGraphicsLayer()
    val resultState = remember { booleanArrayOf(false) }

    Box(
        Modifier
            .size(128.dp)
            .drawWithContent {
                capture.record { this@drawWithContent.drawContent() }
                drawLayer(capture)
            }
    ) {
        // Bright source pattern, recorded into the backdrop layer exactly
        // like SerieeBackground is in production.
        Box(
            Modifier
                .fillMaxSize()
                .lensBackdropSource(backdrop)
                .background(Color(0xFFFF3D00))
        )
        // The lens under test: same modifier and style family as real cards.
        Box(
            Modifier
                .align(Alignment.Center)
                .size(72.dp)
                .liquidLens(backdrop, RoundedCornerShape(18.dp), LensStyle.Card)
        )
    }

    LaunchedEffect(Unit) {
        var pass = false
        var attempts = 0
        // A bright read passes immediately. A dark read does NOT fail
        // immediately: on a slow first frame the lens may simply not have
        // drawn yet, and caching that false negative would disable the
        // lens until the next app/system update. Dark (or not-yet-opaque)
        // reads keep retrying for the whole frame budget; only a scene
        // that stays dark for all of it counts as broken.
        while (!pass && attempts < 40) {
            withFrameNanos { }
            attempts++
            // Give the scene a few frames to lay out, record and draw.
            if (attempts < 4) continue
            pass = runCatching {
                val bitmap = capture.toImageBitmap().asAndroidBitmap()
                if (bitmap.width <= 0 || bitmap.height <= 0) {
                    false
                } else {
                    // Sample the middle of the lens area (the centred 72.dp
                    // box inside the 128.dp scene). The source is a vivid
                    // orange-red, so a working lens keeps the red channel
                    // clearly alive; the broken pipeline returns ~black.
                    // Fully transparent samples mean "not drawn yet", which
                    // the retry loop above treats as inconclusive.
                    val cx = bitmap.width / 2
                    val cy = bitmap.height / 2
                    val step = (bitmap.width * 0.06f).toInt().coerceAtLeast(1)
                    var bestRed = 0
                    for (dx in -1..1) {
                        for (dy in -1..1) {
                            val px = bitmap.getPixel(cx + dx * step, cy + dy * step)
                            if (AndroidColor.alpha(px) > 200) {
                                bestRed = maxOf(bestRed, AndroidColor.red(px))
                            }
                        }
                    }
                    bestRed > 60
                }
            }.getOrDefault(false)
        }
        if (!resultState[0]) {
            resultState[0] = true
            onResult(pass)
        }
    }
}
