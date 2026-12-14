package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Issue #105: the Calendar only looks forward — days before today are dropped. */
class CalendarGroupingTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val today: LocalDate = LocalDate.of(2026, 12, 7)

    private fun millis(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun item(id: String, nextAirAt: Long? = null, releaseDate: Long? = null) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "",
        nextAirAt = nextAirAt, releaseDate = releaseDate,
    )

    @Test
    fun `past dates are excluded`() {
        val past = item("1", nextAirAt = millis(today.minusDays(1)))
        val longPast = item("2", releaseDate = millis(today.minusDays(30)))
        assertTrue(groupCalendarEntries(listOf(past, longPast), zone, today).isEmpty())
    }

    @Test
    fun `today is included even earlier in the day`() {
        val earlyToday = item("1", nextAirAt = millis(today, hour = 0))
        val grouped = groupCalendarEntries(listOf(earlyToday), zone, today)
        assertEquals(listOf("1"), grouped[today]?.map { it.item.id })
    }

    @Test
    fun `future dates are included soonest first`() {
        val later = item("1", nextAirAt = millis(today.plusDays(5)))
        val sooner = item("2", nextAirAt = millis(today.plusDays(2)))
        val grouped = groupCalendarEntries(listOf(later, sooner), zone, today)
        assertEquals(
            listOf(today.plusDays(2), today.plusDays(5)),
            grouped.keys.toList()
        )
    }

    @Test
    fun `items without any date are skipped`() {
        val undated = item("1")
        assertTrue(groupCalendarEntries(listOf(undated), zone, today).isEmpty())
    }

    @Test
    fun `past nextAirAt does not hide a future releaseDate`() {
        val item = item(
            "1",
            nextAirAt = millis(today.minusDays(2)),
            releaseDate = millis(today.plusDays(4)),
        )
        val grouped = groupCalendarEntries(listOf(item), zone, today)
        assertEquals(listOf("1"), grouped[today.plusDays(4)]?.map { it.item.id })
    }

    @Test
    fun `stale past nextAirAt with future releaseDate is labelled a release`() {
        val item = item(
            "1",
            nextAirAt = millis(today.minusDays(2)),
            releaseDate = millis(today.plusDays(4)),
        )
        val entry = groupCalendarEntries(listOf(item), zone, today)
            .values.flatten().single()
        assertEquals(millis(today.plusDays(4)), entry.at)
        assertTrue(entry.isRelease)
    }

    @Test
    fun `earlier future nextAirAt wins over releaseDate and is not a release`() {
        val item = item(
            "1",
            nextAirAt = millis(today.plusDays(1)),
            releaseDate = millis(today.plusDays(4)),
        )
        val entry = groupCalendarEntries(listOf(item), zone, today)
            .values.flatten().single()
        assertEquals(millis(today.plusDays(1)), entry.at)
        assertFalse(entry.isRelease)
    }

    @Test
    fun `tied nextAirAt and releaseDate counts as the airing`() {
        val at = millis(today.plusDays(2))
        val item = item("1", nextAirAt = at, releaseDate = at)
        val entry = groupCalendarEntries(listOf(item), zone, today)
            .values.flatten().single()
        assertFalse(entry.isRelease)
    }

    @Test
    fun `release date is the fallback and is filtered the same way`() {
        val upcoming = item("1", releaseDate = millis(today.plusDays(3)))
        val elapsed = item("2", releaseDate = millis(today.minusDays(3)))
        val grouped = groupCalendarEntries(listOf(upcoming, elapsed), zone, today)
        assertEquals(listOf("1"), grouped.values.flatten().map { it.item.id })
    }
}
