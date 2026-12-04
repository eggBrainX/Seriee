package com.seriee.app.ui

import android.app.Activity
import android.os.Build
import android.view.Display

/** Minimal display-mode data needed for refresh-rate selection. */
data class RefreshRateMode(val modeId: Int, val width: Int, val height: Int, val refreshRate: Float)

/**
 * Picks the best refresh rate to request for a [targetHz] 120 Hz-style mode.
 *
 * Returns the smallest supported rate `>= [targetHz]`, or `null` when nothing
 * qualifies (e.g. a 60 Hz-only panel) so callers don't force a mode the panel
 * can't present. Non-positive entries are ignored; empty → `null`.
 */
fun selectRefreshRate(supportedRefreshRates: List<Float>, targetHz: Float = 120f): Float? =
    supportedRefreshRates.filter { it > 0f && it >= targetHz }.minOrNull()

/**
 * Picks a display mode matching [activeWidth]x[activeHeight] with the smallest
 * refresh rate >= [targetHz]. Returns `null` when no same-resolution mode qualifies.
 */
fun selectRefreshRateMode(
    modes: List<RefreshRateMode>,
    activeWidth: Int,
    activeHeight: Int,
    targetHz: Float = 120f
): RefreshRateMode? =
    modes
        .filter { it.width == activeWidth && it.height == activeHeight && it.refreshRate > 0f && it.refreshRate >= targetHz }
        .minByOrNull { it.refreshRate }

/**
 * Requests a 120 Hz-style refresh mode for this window when the panel supports
 * it; a no-op on slower panels. When [enabled] is false, clears any previous
 * request so the system decides. Prefers a same-resolution display mode and
 * falls back to a window refresh-rate hint. Version-gated + fully guarded —
 * the system/panel/thermals may still decline. Safe to call repeatedly.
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
        } ?: return
        val supportedModes = display.supportedModes?.map {
            RefreshRateMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
        }.orEmpty()
        val activeMode = display.mode
        val sameResMode = if (enabled) {
            selectRefreshRateMode(supportedModes, activeMode.physicalWidth, activeMode.physicalHeight, targetHz)
        } else {
            null
        }
        val fallbackRate = if (enabled && sameResMode == null) {
            selectRefreshRate(supportedModes.map { it.refreshRate }, targetHz)
        } else {
            null
        }

        val attrs = window.attributes
        if (sameResMode != null) {
            attrs.preferredDisplayModeId = sameResMode.modeId
            attrs.preferredRefreshRate = sameResMode.refreshRate
        } else if (fallbackRate != null) {
            // No same-resolution mode id match; request refresh rate and let
            // the system pick a compatible mode.
            attrs.preferredDisplayModeId = 0
            attrs.preferredRefreshRate = fallbackRate
        } else {
            attrs.preferredDisplayModeId = 0
            attrs.preferredRefreshRate = 0f
        }
        window.attributes = attrs
    }
}
