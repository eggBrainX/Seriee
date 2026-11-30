package com.seriee.app.ui

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Accent used when a poster yields no usable colour (the pre-redesign violet). */
const val SHARE_ACCENT_FALLBACK: Int = 0xFFA78BFA.toInt()

/**
 * Picks an accent colour from poster pixels (packed ARGB ints).
 *
 * Only reasonably saturated, mid-brightness pixels vote: each contributes its
 * hue on a circular mean weighted by saturation, so one dominant colour family
 * wins instead of a muddy RGB average. The result is normalised into a
 * saturation/value band that stays readable as a chip fill and progress-bar
 * colour on the share card's dark scrim. Pure math on ints — no Android
 * classes — so it is unit-testable on the JVM.
 */
fun dominantAccentColor(pixels: IntArray): Int {
    if (pixels.isEmpty()) return SHARE_ACCENT_FALLBACK
    var sumX = 0.0
    var sumY = 0.0
    var sumS = 0.0
    var sumV = 0.0
    var weight = 0.0
    for (px in pixels) {
        val alpha = (px ushr 24) and 0xFF
        if (alpha < 128) continue
        val r = ((px shr 16) and 0xFF) / 255f
        val g = ((px shr 8) and 0xFF) / 255f
        val b = (px and 0xFF) / 255f
        val cmax = max(r, max(g, b))
        val cmin = min(r, min(g, b))
        val delta = cmax - cmin
        if (cmax <= 0f || delta <= 0f) continue
        val saturation = delta / cmax
        val value = cmax
        if (saturation < 0.25f || value < 0.22f || value > 0.97f) continue
        val hue = when (cmax) {
            r -> 60.0 * (((g - b) / delta) % 6.0)
            g -> 60.0 * (((b - r) / delta) + 2.0)
            else -> 60.0 * (((r - g) / delta) + 4.0)
        }
        val w = saturation.toDouble()
        val rad = Math.toRadians(hue)
        sumX += cos(rad) * w
        sumY += sin(rad) * w
        sumS += saturation * w
        sumV += value * w
        weight += w
    }
    if (weight == 0.0) return SHARE_ACCENT_FALLBACK
    var hue = Math.toDegrees(atan2(sumY, sumX))
    if (hue < 0.0) hue += 360.0
    val saturation = (sumS / weight).coerceIn(0.45, 0.85)
    val value = (sumV / weight).coerceIn(0.62, 0.88)
    return hsvToArgb(hue, saturation, value)
}

private fun hsvToArgb(hue: Double, saturation: Double, value: Double): Int {
    val c = value * saturation
    val x = c * (1.0 - kotlin.math.abs((hue / 60.0) % 2.0 - 1.0))
    val m = value - c
    val (rp, gp, bp) = when {
        hue < 60.0 -> Triple(c, x, 0.0)
        hue < 120.0 -> Triple(x, c, 0.0)
        hue < 180.0 -> Triple(0.0, c, x)
        hue < 240.0 -> Triple(0.0, x, c)
        hue < 300.0 -> Triple(x, 0.0, c)
        else -> Triple(c, 0.0, x)
    }
    val r = ((rp + m) * 255.0).toInt().coerceIn(0, 255)
    val g = ((gp + m) * 255.0).toInt().coerceIn(0, 255)
    val b = ((bp + m) * 255.0).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
