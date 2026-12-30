package com.seriee.app.reminder

/**
 * Pure countdown math. Days are elapsed 24 h periods, not calendar-date
 * boundary crossings: an airing one hour away tomorrow at 00:30 is
 * "in 1 h", not "in 1 d" (hunt9 #23). Callers prefer the day label
 * only once a full day actually remains, and the detailed label's
 * day + remainder hours now come from the same elapsed basis.
 */
object CountdownRules {
    fun daysCeil(now: Long, target: Long?): Int =
        if (target == null || target <= now) 0
        else ((target - now) / 86_400_000L).toInt()

    fun hoursFloor(now: Long, target: Long?): Int =
        if (target == null || target <= now) 0 else ((target - now) / 3_600_000L).toInt()

    fun minutesFloor(now: Long, target: Long?): Int =
        if (target == null || target <= now) 0 else ((target - now) / 60_000L).toInt()
}
