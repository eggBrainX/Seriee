package com.seriee.app.ui

import android.app.Activity
import android.os.Build

/**
 * Picks the best refresh rate to request for a [targetHz] 120 Hz-style mode.
 *
 * Returns the smallest supported rate `>= [targetHz]`, or `null` when nothing
 * qualifies (e.g. a 60 Hz-only panel) so callers don't force a mode the panel
 * can't present. Non-positive entries are ignored; empty → `null`. (A `null`
 * `supportedModes` list from Android is converted to empty by the caller.)
 */
fun selectRefreshRate(supportedRefreshRates: List<Float>, targetHz: Float = 120f): Float? =
    supportedRefreshRates.filter { it > 0f && it >= targetHz }.minOrNull()

/**
 * Requests the best 120 Hz-style refresh mode for this window when the panel
 * supports it; a no-op on slower panels. When [enabled] is false, clears any
 * previous request so the system decides. Version-gated + fully guarded — the
 * system/panel/thermals may still decline. Safe to call repeatedly.
 */
fun Activity.applyPreferredRefreshRate(targetHz: Float = 120f, enabled: Boolean = true) {
    runCatching {
        val window = window ?: return
        // Use the activity/window display (not a global default) so we query
        // modes for the display this window is actually on.
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION") windowManager.defaultDisplay
        }
        val supportedModes = display?.supportedModes ?: emptyArray()
        val chosen = if (enabled) selectRefreshRate(supportedModes.map { it.refreshRate }, targetHz) else null
        val attrs = window.attributes
        if (chosen == null) {
            // No fast-enough mode, or disabled: clear our request, let the system decide.
            attrs.preferredRefreshRate = 0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) attrs.preferredDisplayModeId = -1
        } else {
            attrs.preferredRefreshRate = chosen
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val mode = supportedModes
                    .filter { it.refreshRate >= targetHz }
                    .minByOrNull { it.refreshRate }
                mode?.let { attrs.preferredDisplayModeId = it.modeId }
            }
        }
        window.attributes = attrs
        // Best-effort app-rendered-surface hint (API 30+). App-window 120 Hz is
        // requested above; Compose's app-window Surface isn't public, so this
        // only applies if a SurfaceView holder with a valid Surface exists.
        if (chosen != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val surface = (window.decorView as? android.view.SurfaceView)?.holder?.surface
            if (surface != null && surface.isValid) {
                surface.setFrameRate(chosen, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            }
        }
    }
}
