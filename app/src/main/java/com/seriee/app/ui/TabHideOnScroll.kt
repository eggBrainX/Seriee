package com.seriee.app.ui

/**
 * Pure state machine for hiding the bottom tab bar while scrolling.
 *
 * Redo of the closed collapse-to-one-button design (#481): the bar now
 * hides completely once the user has scrolled down past
 * [hideThresholdPx], and comes back when the user scrolls up past
 * [showThresholdPx], reaches the top of a list, switches tabs, or stops
 * scrolling for [IDLE_SHOW_DELAY_MS] (the shell owns that timer and calls
 * [onIdleTimeout]).
 *
 * Deltas follow NestedScrollConnection's sign convention: a negative
 * delta means the content is moving up (the user is scrolling down the
 * list), a positive delta means scrolling back up. Direction changes
 * reset the opposite accumulator so jitter never flips the bar.
 */
internal class TabHideController(
    enabled: Boolean = true,
    var hideThresholdPx: Float = 0f,
    var showThresholdPx: Float = 0f
) {
    var enabled: Boolean = enabled
        private set

    var visible: Boolean = true
        private set

    private var downAccumPx = 0f
    private var upAccumPx = 0f

    fun setEnabled(value: Boolean) {
        val wasEnabled = enabled
        enabled = value
        // Toggling either way starts from a visible bar: disabling must
        // never strand it hidden, and enabling promises the FAB stays
        // put, so a stale hidden state must not carry over (#516).
        if (!value || !wasEnabled) show()
    }

    /**
     * Feed one fling (NestedScrollSource.SideEffect) delta (#516).
     * Fling momentum is still scrolling: a downward fling keeps the
     * bar hidden (and the shell restarts its idle timer per fling
     * delta, so the bar cannot reappear mid-fling), while an upward
     * fling reveals it without waiting for the idle timeout.
     */
    fun onFlingDelta(deltaY: Float) = onScrollDelta(deltaY)

    /** Feed one user-input vertical scroll delta (NestedScroll sign). */
    fun onScrollDelta(deltaY: Float) {
        if (!enabled || deltaY == 0f) return
        if (deltaY < 0f) {
            upAccumPx = 0f
            downAccumPx += -deltaY
            if (downAccumPx >= hideThresholdPx) visible = false
        } else {
            downAccumPx = 0f
            upAccumPx += deltaY
            if (upAccumPx >= showThresholdPx) visible = true
        }
    }

    /** Unconsumed upward scroll: the list is already at its top. */
    fun onReachedTop() = show()

    /** No scrolling for [IDLE_SHOW_DELAY_MS]. */
    fun onIdleTimeout() = show()

    /** Tab switch (tap or swipe) always brings the bar back. */
    fun onTabSwitch() = show()

    fun show() {
        visible = true
        downAccumPx = 0f
        upAccumPx = 0f
    }

    companion object {
        /** Egi's spec: reappear after 2 seconds without scrolling. */
        const val IDLE_SHOW_DELAY_MS = 2_000L
    }
}
