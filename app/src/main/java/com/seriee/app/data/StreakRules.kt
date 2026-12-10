package com.seriee.app.data

import java.time.LocalDate

/** Persisted daily-streak state. See [StreakRules.advance]. */
data class StreakState(
    val streakDays: Int,
    val bestStreak: Int,
    val lastWatchDay: String,
    val watchDays: Set<String>,
)

/**
 * Daily streak rules shared by the ViewModel and the widget.
 *
 * Watch activity is bucketed by local calendar day: same day = no change,
 * yesterday = +1, any larger gap = reset to 1. [watchDays] keeps the last week
 * of activity for the insights heat-map.
 */
object StreakRules {
    private const val WINDOW_DAYS = 6L

    /** Sanity cap for a streak restored from a backup (~100 years of days). */
    const val MAX_STREAK_DAYS = 36_500

    /**
     * How far ahead of the local day a stored watch day may legitimately be:
     * crossing the date line shifts the local date by at most a day or so, so
     * anything further out is corrupt or crafted data, not travel.
     */
    private const val MAX_FUTURE_DAYS = 2L

    private fun parseDay(raw: String): LocalDate? =
        runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

    /**
     * Clamps a streak coming from untrusted storage (a restored backup, or
     * prefs written by another version) into sane bounds: counts within
     * `0..[MAX_STREAK_DAYS]` with best at least the current streak, a
     * parseable last-watch day no further than [MAX_FUTURE_DAYS] ahead
     * (further is clamped back to today), and a [watchDays] set holding only
     * valid dates inside the heat-map window around today. A last-watch day
     * in the past is kept as-is however old: the next [advance] decides
     * whether the streak continues or resets.
     */
    fun sanitize(current: StreakState, today: LocalDate = LocalDate.now()): StreakState {
        val days = current.streakDays.coerceIn(0, MAX_STREAK_DAYS)
        val best = maxOf(days, current.bestStreak.coerceIn(0, MAX_STREAK_DAYS))
        val last = parseDay(current.lastWatchDay)?.let {
            if (it.isAfter(today.plusDays(MAX_FUTURE_DAYS))) today else it
        }
        val windowStart = today.minusDays(WINDOW_DAYS)
        val windowEnd = today.plusDays(MAX_FUTURE_DAYS)
        val watchDays = current.watchDays
            .mapNotNull { parseDay(it) }
            .filter { !it.isBefore(windowStart) && !it.isAfter(windowEnd) }
            .map { it.toString() }
            .toSet()
        return StreakState(days, best, last?.toString() ?: "", watchDays)
    }

    fun advance(current: StreakState, today: LocalDate = LocalDate.now()): StreakState {
        val todayStr = today.toString()
        val last = parseDay(current.lastWatchDay)
        // A stored streak below 1 alongside a recorded watch day is
        // inconsistent (e.g. a restored backup with days=0): the activity
        // that produced that day still counts as a one-day streak.
        val base = current.streakDays.coerceAtLeast(1)
        val newStreak = when {
            last == null -> 1
            // Activity today (or on a future local day after date-line
            // travel) never lowers the streak, and a zero streak floors
            // at 1 instead of staying 0 all day.
            last == today || last.isAfter(today) -> base
            last == today.minusDays(1) -> base + 1
            else -> 1
        }.coerceAtMost(MAX_STREAK_DAYS)
        val newBest = maxOf(current.bestStreak.coerceAtLeast(0), newStreak)
            .coerceAtMost(MAX_STREAK_DAYS)
        // Never move the last-watch day backwards: travelling back across
        // the date line and forward again must not re-earn a calendar day
        // that was already counted.
        val anchor = if (last != null && last.isAfter(today)) last else today
        val cutoff = anchor.minusDays(WINDOW_DAYS)
        val newDays = (current.watchDays + todayStr)
            .mapNotNull { parseDay(it) }
            .filter { (it == today || !it.isBefore(cutoff)) && !it.isAfter(anchor) }
            .map { it.toString() }
            .toSet()
        return StreakState(newStreak, newBest, anchor.toString(), newDays)
    }
}
