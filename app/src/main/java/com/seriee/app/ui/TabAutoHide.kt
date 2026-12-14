package com.seriee.app.ui

/**
 * Collapse state logic for the tab bar auto-hide (issue #480).
 *
 * Pure and clock-free so it is unit-testable: the shell owns the actual
 * `collapsed` snapshot state and feeds vertical nested-scroll deltas in
 * (negative = scrolling down through the list, positive = back up, the
 * [androidx.compose.ui.input.nestedscroll.NestedScrollConnection]
 * convention). Downward travel must accumulate [collapseThresholdPx]
 * before collapsing and upward travel [expandThresholdPx] before
 * expanding, so a direction change first has to undo the accumulator —
 * small jitters never flap the bar. Idle timeout, tap, tab switch and
 * reaching the top are explicit [expand] calls from the shell.
 */
internal class TabAutoHideController(
    private val collapseThresholdPx: Float,
    private val expandThresholdPx: Float = collapseThresholdPx / 2f,
) {
    private val accumulator = DirectionalScrollAccumulator()

    /**
     * Returns the collapsed state after consuming [deltaY]. With the
     * feature disabled the bar is always expanded and no travel accrues,
     * so re-enabling mid-scroll cannot collapse from stale deltas.
     */
    fun onScroll(deltaY: Float, collapsed: Boolean, enabled: Boolean): Boolean {
        if (!enabled) {
            accumulator.reset()
            return false
        }
        if (deltaY == 0f) return collapsed
        val total = accumulator.add(deltaY)
        return when {
            !collapsed && total <= -collapseThresholdPx -> {
                accumulator.reset()
                true
            }
            collapsed && total >= expandThresholdPx -> {
                accumulator.reset()
                false
            }
            else -> collapsed
        }
    }

    /** Explicit expansion (idle, tap, tab switch, top): always expanded. */
    fun expand(): Boolean {
        accumulator.reset()
        return false
    }
}
