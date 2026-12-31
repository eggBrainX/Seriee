package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarRedesignTest {

    private fun entry(
        status: WatchStatus = WatchStatus.Watching,
        nextEpisode: Int? = 3,
        totalEp: Int = 8,
        currentEp: Int = 2,
        lastAired: Int? = 2,
        isRelease: Boolean = false
    ): CalendarEntry {
        val item = MediaItem(
            id = "1",
            title = "Show",
            type = MediaType.Series,
            status = status,
            poster = "",
            season = 2,
            currentEp = currentEp,
            totalEp = totalEp,
            seasons = listOf(Season(number = 2, currentEp = currentEp, totalEp = totalEp)),
            nextEpisode = nextEpisode,
            nextEpisodeSeason = 2,
            lastAiredEpisode = lastAired,
            lastAiredEpisodeSeason = 2
        )
        return CalendarEntry(LocalDate.of(2026, 12, 25), 0L, item, isRelease)
    }

    @Test
    fun filtersWatchingAndPremiereFinale() {
        val watching = entry()
        val planned = entry(status = WatchStatus.PlanToWatch)
        val premiere = entry(nextEpisode = 1, currentEp = 0, lastAired = null)
        val finale = entry(nextEpisode = 8, currentEp = 7, lastAired = 7)
        val all = listOf(watching, planned, premiere, finale)
        assertEquals(all, filterCalendarEntries(all, CalendarFilter.All))
        assertEquals(
            listOf(watching, premiere, finale),
            filterCalendarEntries(all, CalendarFilter.Watching)
        )
        assertEquals(
            listOf(premiere, finale),
            filterCalendarEntries(all, CalendarFilter.PremiereFinale)
        )
        assertFalse(watching.isPremiereOrFinale())
        assertTrue(entry(isRelease = true).isPremiereOrFinale())
    }

    @Test
    fun catchUpCountsAiredUnwatched() {
        assertEquals(0, entry(currentEp = 2, lastAired = 2).catchUpCount())
        assertEquals(3, entry(currentEp = 2, lastAired = 5).catchUpCount())
        assertEquals(0, entry(currentEp = 5, lastAired = 5).catchUpCount())
    }

    @Test
    fun monthGridIsMondayFirstWholeWeeks() {
        val dates = monthGridDates(YearMonth.of(2026, 12), java.time.DayOfWeek.MONDAY)
        assertEquals(0, dates.size % 7)
        assertEquals(java.time.DayOfWeek.MONDAY, dates.first().dayOfWeek)
        val sundayFirst = monthGridDates(YearMonth.of(2026, 12), java.time.DayOfWeek.SUNDAY)
        assertEquals(java.time.DayOfWeek.SUNDAY, sundayFirst.first().dayOfWeek)
        assertTrue(dates.contains(LocalDate.of(2026, 12, 1)))
        assertTrue(dates.contains(LocalDate.of(2026, 12, 31)))
    }

    @Test
    fun countdownPartsRoundUpMinutes() {
        assertEquals(Triple(1L, 2L, 30L), countdownParts(0L, (26 * 60 + 30) * 60_000L))
        assertEquals(Triple(0L, 0L, 1L), countdownParts(0L, 1L))
        assertEquals(Triple(0L, 0L, 0L), countdownParts(10L, 5L))
    }
}
