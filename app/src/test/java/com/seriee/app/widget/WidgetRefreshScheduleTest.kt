package com.seriee.app.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The daily widget alarm is one-shot to the next local midnight (#198). */
class WidgetRefreshScheduleTest {

    private fun at(zone: String, year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone(zone)).apply {
            clear()
            set(year, month - 1, day, hour, 30, 0)
        }.timeInMillis

    private fun next(zone: String, now: Long): Long =
        WidgetRefreshSchedule.nextMidnightMillis(
            now,
            Calendar.getInstance(TimeZone.getTimeZone(zone)),
        )

    @Test
    fun `next midnight is the coming local midnight`() {
        val zone = "Asia/Jakarta"
        assertEquals(
            at(zone, 2026, 12, 12, 0).let { it - 30 * 60_000L },
            next(zone, at(zone, 2026, 12, 11, 21)),
        )
    }

    @Test
    fun `spring forward day is 23 hours, not a fixed 24`() {
        // America/New_York springs forward 2026-03-08: midnight-to-midnight
        // that day is 23 h. A fixed INTERVAL_DAY alarm would fire at 01:00.
        val zone = "America/New_York"
        val start = next(zone, at(zone, 2026, 3, 7, 12))
        val following = next(zone, start + 60_000)
        assertEquals(23L * 60 * 60 * 1000, following - start)
    }

    @Test
    fun `fall back day is 25 hours`() {
        val zone = "America/New_York"
        val start = next(zone, at(zone, 2026, 10, 31, 12))
        val following = next(zone, start + 60_000)
        assertEquals(25L * 60 * 60 * 1000, following - start)
    }
}
