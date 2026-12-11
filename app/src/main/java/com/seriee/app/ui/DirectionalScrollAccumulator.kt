package com.seriee.app.ui

/**
 * Accumulates vertical scroll deltas per direction for threshold-based UI.
 *
 * Keeps one signed running total; a delta in the opposite direction first
 * resets it to zero, so movement only ever counts toward a threshold in the
 * direction it is currently travelling. [add] returns the new total.
 */
internal class DirectionalScrollAccumulator {

    var accumulated = 0f
        private set

    fun add(deltaY: Float): Float {
        if (deltaY < 0f) {
            if (accumulated > 0f) accumulated = 0f
        } else if (deltaY > 0f) {
            if (accumulated < 0f) accumulated = 0f
        }
        accumulated += deltaY
        return accumulated
    }

    fun reset() {
        accumulated = 0f
    }
}
