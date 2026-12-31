package com.seriee.app.widget

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.OngoingSeasonRules
import com.seriee.app.data.ReminderTiming
import com.seriee.app.data.ShareQuickAdd
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.reminder.REMINDER_NS_AIRING
import com.seriee.app.reminder.reminderNotificationTag
import com.seriee.app.tile.NextEpisodeTileLogic
import com.seriee.app.ui.ProgressSwipeAction
import com.seriee.app.ui.progressSwipeAction
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Hunt10WidgetsA11yTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private fun ts(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun item(
        id: String,
        status: WatchStatus = WatchStatus.Watching,
        releaseDate: Long? = null,
        nextAirAt: Long? = null,
        totalEp: Int = 12,
        currentEp: Int = 0,
    ) = MediaItem(
        id = id, title = "Fictional $id", type = MediaType.Series,
        status = status, poster = "", releaseDate = releaseDate,
        nextAirAt = nextAirAt, totalEp = totalEp, currentEp = currentEp,
    )

    @Test
    fun morningOfClampsBeforeEarlyAiring() {
        val air = ts(LocalDate.of(2026, 12, 26), 0) + 30 * 60_000L
        val moment = OngoingSeasonRules.reminderMoment(ReminderTiming.MorningOf, air, zone)
        assertTrue(moment < air)
        assertEquals(air - 3_600_000L, moment)
    }

    @Test
    fun dayBeforeKeepsLocalTimeAcrossDst() {
        val ny = ZoneId.of("America/New_York")
        val air = LocalDate.of(2026, 3, 9).atTime(20, 0).atZone(ny)
        val moment = OngoingSeasonRules.reminderMoment(
            ReminderTiming.DayBefore, air.toInstant().toEpochMilli(), ny,
        )
        val local = java.time.Instant.ofEpochMilli(moment).atZone(ny)
        assertEquals(20, local.hour)
        assertEquals(8, local.dayOfMonth)
    }

    @Test
    fun airingTodayIncludesPremiereReleaseDate() {
        val now = ts(LocalDate.of(2026, 12, 2))
        val premiere = item(
            "p", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 12, 2), 18),
        )
        val rows = WidgetData.airingToday(listOf(premiere), now, zone)
        assertEquals(listOf("p"), rows.map { it.item.id })
    }

    @Test
    fun onThisDayHidesDeletedAndFuture() {
        val now = ts(LocalDate.of(2026, 12, 2))
        val deleted = WatchEvent(
            "gone", "Gone", MediaType.Series, 1, 1, 1,
            ts(LocalDate.of(2025, 12, 2)),
        )
        assertNull(WidgetData.onThisDay(emptyList(), listOf(deleted), now, zone))
        val future = WatchEvent(
            "a", "A", MediaType.Series, 1, 1, 1,
            ts(LocalDate.of(2027, 1, 1)),
        )
        assertNull(WidgetData.onThisDay(listOf(item("a")), listOf(future), now, zone))
    }

    @Test
    fun backlogDoesNotOverflowAndCorruptCountsDropped() {
        val huge = item(
            "h", status = WatchStatus.PlanToWatch,
            totalEp = Int.MAX_VALUE, currentEp = 0,
        ).copy(episodeDurationMin = 600)
        val backlog = WidgetData.backlog(listOf(huge))
        assertTrue(backlog.estimatedMinutes > 0)
        assertTrue(backlog.unwatchedEpisodes > 0)
        val now = ts(LocalDate.of(2026, 12, 2))
        val corrupt = WatchEvent("a", "A", MediaType.Series, 1, 1, 0, now)
        assertEquals(
            0,
            WidgetData.weeklyStats(listOf(item("a")), listOf(corrupt), now, 0, zone)
                .totalEpisodes,
        )
    }

    @Test
    fun shareParseCapsAndTileInitialAndSwipeRtl() {
        val parsed = ShareQuickAdd.parse("x".repeat(50_000), "y".repeat(500))
        assertTrue(parsed == null || parsed.titleHint.length <= 200)
        assertFalse(NextEpisodeTileLogic.initialDisplayedLocked())
        assertNull(NextEpisodeTileLogic.tapTargetId(null, false, "unseen"))
        assertEquals(
            ProgressSwipeAction.MarkNext,
            progressSwipeAction(-201f, 200f, canMarkNext = true, canSnooze = true, rtl = true),
        )
        assertFalse(
            reminderNotificationTag(REMINDER_NS_AIRING, "a/b") ==
                reminderNotificationTag(REMINDER_NS_AIRING, "a-b")
        )
    }
}
