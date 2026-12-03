package com.seriee.app.ui

/**
 * Picks the best refresh rate to request for a [targetHz] 120 Hz-style mode.
 *
 * Returns the smallest supported rate `>= [targetHz]`, or `null` when nothing
 * qualifies (e.g. a 60 Hz-only panel) so callers don't force a mode the panel
 * can't present. Non-positive entries are ignored; `null`/empty → `null`.
 */
fun selectRefreshRate(supportedRefreshRates: List<Float>, targetHz: Float = 120f): Float? =
    supportedRefreshRates.filter { it > 0f && it >= targetHz }.minOrNull()
