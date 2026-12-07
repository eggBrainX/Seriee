package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Issue #106: the Calendar screen derives "today" from the ticking clock
 * (rememberNow) and the current zone on every recomposition. These tests
 * pin that contract through [calendarState] — the exact function the
 * screen calls with its live clock reading — so freezing today/zone at
 * first composition (e.g. an unkeyed remember of LocalDate.now()) or
 * dropping the now/zone inputs breaks them, even though the pure grouping
 * in CalendarGroupingTest would stay green.
 */
class CalendarStateTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun millisAt(zone: ZoneId, date: LocalDate, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(date, LocalTime.of(hour, minute))
            .atZone(zone).toInstant().toEpochMilli()

    private fun item(id: String, nextAirAt: Long? = null, releaseDate: Long? = null) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "",
        nextAirAt = nextAirAt, releaseDate = releaseDate,
    )

    @Test
    fun `today advances when now crosses local midnight`() {
        val day = LocalDate.of(2026, 12, 7)
        val before = calendarState(emptyList(), millisAt(utc, day, 23, 59), utc)
        val after = calendarState(emptyList(), millisAt(utc, day.plusDays(1), 0, 1), utc)
        assertEquals(day, before.today)
        assertEquals(day.plusDays(1), after.today)
    }

    @Test
    fun `an item drops out once now moves past its day`() {
        val day = LocalDate.of(2026, 12, 7)
        val show = item("1", nextAirAt = millisAt(utc, day, 20))
        val onTheDay = calendarState(listOf(show), millisAt(utc, day, 12), utc)
        val nextDay = calendarState(listOf(show), millisAt(utc, day.plusDays(1), 0, 30), utc)
        assertEquals(listOf("1"), onTheDay.grouped[day]?.map { it.item.id })
        assertTrue(nextDay.grouped.isEmpty())
    }

    @Test
    fun `an item earlier today is still shown`() {
        val day = LocalDate.of(2026, 12, 7)
        val early = item("1", nextAirAt = millisAt(utc, day, 0, 30))
        val state = calendarState(listOf(early), millisAt(utc, day, 18), utc)
        assertEquals(day, state.today)
        assertEquals(listOf("1"), state.grouped[day]?.map { it.item.id })
    }

    @Test
    fun `the same instant yields a different today in a different zone`() {
        // 2026-12-07 11:30 UTC is already 2026-12-08 00:30 in Auckland (UTC+13).
        val instant = millisAt(utc, LocalDate.of(2026, 12, 7), 11, 30)
        val auckland = ZoneId.of("Pacific/Auckland")
        assertEquals(LocalDate.of(2026, 12, 7), calendarState(emptyList(), instant, utc).today)
        assertEquals(LocalDate.of(2026, 12, 8), calendarState(emptyList(), instant, auckland).today)
    }

    @Test
    fun `changing the zone regroups the same item onto a different local day`() {
        // Airs 2026-12-08 02:00 UTC: Dec 8 in Auckland, still Dec 7 in New York.
        val airAt = millisAt(utc, LocalDate.of(2026, 12, 8), 2)
        val show = item("1", nextAirAt = airAt)
        val now = millisAt(utc, LocalDate.of(2026, 12, 7), 12)
        val newYork = calendarState(listOf(show), now, ZoneId.of("America/New_York"))
        val auckland = calendarState(listOf(show), now, ZoneId.of("Pacific/Auckland"))
        assertEquals(listOf(LocalDate.of(2026, 12, 7)), newYork.grouped.keys.toList())
        assertEquals(listOf(LocalDate.of(2026, 12, 8)), auckland.grouped.keys.toList())
    }

    @Test
    fun `today advances across a DST spring-forward day`() {
        // America/New_York springs forward on 2026-03-08 (02:00 -> 03:00).
        val ny = ZoneId.of("America/New_York")
        val mar7 = LocalDate.of(2026, 3, 7)
        val before = calendarState(emptyList(), millisAt(ny, mar7, 23, 59), ny)
        val after = calendarState(emptyList(), millisAt(ny, mar7.plusDays(1), 0, 1), ny)
        assertEquals(mar7, before.today)
        assertEquals(mar7.plusDays(1), after.today)
    }

    @Test
    fun `an item on the DST spring-forward morning groups under its local day`() {
        val ny = ZoneId.of("America/New_York")
        val mar8 = LocalDate.of(2026, 3, 8)
        // 03:30 EDT on Mar 8 — just after the 02:00 hour is skipped.
        val show = item("1", nextAirAt = millisAt(ny, mar8, 3, 30))
        val state = calendarState(listOf(show), millisAt(ny, mar8, 0, 30), ny)
        assertEquals(mar8, state.today)
        assertEquals(listOf("1"), state.grouped[mar8]?.map { it.item.id })
    }
}
