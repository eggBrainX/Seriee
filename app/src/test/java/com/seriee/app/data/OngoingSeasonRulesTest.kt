package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class OngoingSeasonRulesTest {
    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")
    private fun at(y: Int, m: Int, d: Int, h: Int = 18): Long =
        LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    private fun family(nowNext: Long = at(2026, 12, 26)) = MediaItem(
        id = "fp", title = "Family Planning", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "",
        seasons = listOf(Season(1, 0, 6), Season(2, 0, 8)),
        airing = true, airingStarted = true,
        nextEpisode = 2, nextEpisodeSeason = 2, nextAirAt = nowNext,
        lastAiredEpisode = 1, lastAiredEpisodeSeason = 2, lastAiredAt = at(2026, 12, 19),
        reminderEnabled = true,
    )

    @Test fun activeSeasonIsAiringSeasonNotCombined() {
        assertEquals(2, OngoingSeasonRules.activeSeason(family())!!.number)
        assertEquals(14, family().totalEpisodes)
    }

    @Test fun progressiveRevealOnlyAiredCheckable() {
        val item = family(); val now = at(2026, 12, 20)
        assertEquals(6, OngoingSeasonRules.airedCount(item, item.seasons[0], now))
        assertEquals(1, OngoingSeasonRules.airedCount(item, item.seasons[1], now))
        assertTrue(OngoingSeasonRules.isEpisodeAired(item, item.seasons[1], 1, now))
        assertFalse(OngoingSeasonRules.isEpisodeAired(item, item.seasons[1], 2, now))
        assertEquals(1, OngoingSeasonRules.catchUpCount(item, item.seasons[1], now))
    }

    @Test fun missedEpisodeProjectsWeeklyChain() {
        val item = family(nowNext = at(2026, 12, 19))
        val now = at(2026, 12, 21)
        assertTrue(OngoingSeasonRules.missedEpisode(item, now))
        assertEquals(at(2026, 12, 26), OngoingSeasonRules.projectedNextAir(item, now, zone))
    }

    @Test fun reminderTimings() {
        val air = at(2026, 12, 26)
        assertEquals(air, OngoingSeasonRules.reminderMoment(ReminderTiming.AtRelease, air, zone))
        assertEquals(air - 3_600_000L, OngoingSeasonRules.reminderMoment(ReminderTiming.OneHourBefore, air, zone))
        assertEquals(at(2026, 12, 26, 8), OngoingSeasonRules.reminderMoment(ReminderTiming.MorningOf, air, zone))
        assertEquals(at(2026, 12, 25), OngoingSeasonRules.reminderMoment(ReminderTiming.DayBefore, air, zone))
    }

    @Test fun manualScheduleOverrideWins() {
        val item = family().copy(scheduleOverrideDay = 7, scheduleOverrideMinute = 20 * 60)
        val sched = OngoingSeasonRules.weeklySchedule(item, zone)!!
        assertTrue(sched.manual)
        assertEquals(java.time.DayOfWeek.SUNDAY, sched.dayOfWeek)
        assertEquals(20, sched.time.hour)
    }

    @Test fun reminderSeasonExplicitAndFinaleHiatus() {
        val item = family().copy(reminderSeason = 1)
        assertEquals(1, OngoingSeasonRules.reminderSeason(item)!!.number)
        val finale = family().copy(nextEpisode = 8)
        assertTrue(OngoingSeasonRules.isFinale(finale, finale.seasons[1]))
        val hiatus = family(nowNext = at(2027, 1, 30))
        assertTrue(OngoingSeasonRules.isHiatus(hiatus, at(2026, 12, 20)))
    }

    @Test fun statsFromHistory() {
        val item = family()
        val history = listOf(
            WatchEvent("fp", "Family Planning", MediaType.Series, 2, 1, 1, at(2026, 12, 19)),
            WatchEvent("fp", "Family Planning", MediaType.Series, 1, 6, 1, at(2026, 12, 12)),
        )
        val stats = OngoingSeasonRules.stats(item, history, at(2026, 12, 20), zone)
        assertEquals(2, stats.sampled)
        assertTrue(stats.weeklyStreak >= 1)
    }
}
