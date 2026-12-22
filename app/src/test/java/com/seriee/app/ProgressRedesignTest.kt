package com.seriee.app

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import com.seriee.app.ui.ProgressQuickFilter
import com.seriee.app.ui.ProgressSection
import com.seriee.app.ui.matchesQuickFilter
import com.seriee.app.ui.progressSectionOf
import com.seriee.app.ui.remainingMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressRedesignTest {
    private fun item(
        current: Int = 0,
        total: Int = 8,
        lastAiredAt: Long? = null,
        nextAirAt: Long? = null
    ) = MediaItem(
        id = "x", title = "Glass Garden", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = current,
        totalEp = total, lastAiredAt = lastAiredAt, nextAirAt = nextAirAt,
        episodeDurationMin = 45
    )

    private val noon = java.time.LocalDateTime.of(2026, 12, 22, 12, 0)
        .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun sectionTonightWhenAiredToday() {
        assertEquals(ProgressSection.Tonight, progressSectionOf(item(2, lastAiredAt = noon - 3_600_000), noon))
    }

    @Test fun sectionWatchingAndNotStarted() {
        assertEquals(ProgressSection.Watching, progressSectionOf(item(2), noon))
        assertEquals(ProgressSection.NotStarted, progressSectionOf(item(0), noon))
    }

    @Test fun quickFilters() {
        assertTrue(item(7).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertFalse(item(2).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        // A 2-episode title with nothing watched is NotStarted, not
        // "almost done": the watched-in-last-two range includes 0.
        assertFalse(item(0, total = 2).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertTrue(item(1, total = 2).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertTrue(item(0).matchesQuickFilter(ProgressQuickFilter.NotStarted, noon))
        assertTrue(item(2, lastAiredAt = noon).matchesQuickFilter(ProgressQuickFilter.NewEpisode, noon))
    }

    @Test fun remainingUsesRealDuration() {
        assertEquals(135, remainingMinutes(item(5)))
        assertEquals(0, remainingMinutes(item(8)))
    }
}
