package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MarathonModeTest {

    private fun series(
        id: String = "a",
        title: String = "Show",
        watched: Int,
        total: Int,
        status: WatchStatus = WatchStatus.Watching
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = status,
        poster = "",
        seasons = listOf(Season(number = 1, currentEp = watched, totalEp = total))
    )

    private fun plan(
        pace: Int = 3,
        startedOn: String = "2026-12-13",
        startWatched: Int = 0
    ) = MarathonPlan(itemId = "a", pacePerDay = pace, startedOn = startedOn, startWatched = startWatched)

    @Test
    fun `finish estimate counts today as the first day`() {
        val today = LocalDate.parse("2026-12-13")
        // 7 left at 3/day = 3 days: today, tomorrow, the day after.
        val status = MarathonMode.status(plan(), series(watched = 5, total = 12), today)
        assertEquals(7, status.remaining)
        assertEquals(3, status.daysLeft)
        assertEquals(LocalDate.parse("2026-12-15"), status.finishDate)
        // Already watched 5 today at pace 3: today's target is covered.
        assertEquals(0, status.targetToday)
    }

    @Test
    fun `finishing within one day ends today`() {
        val today = LocalDate.parse("2026-12-13")
        val status = MarathonMode.status(plan(pace = 5), series(watched = 10, total = 12), today)
        assertEquals(1, status.daysLeft)
        assertEquals(today, status.finishDate)
        // Watched 10 today at pace 5: ahead enough that today's target
        // is already covered (and never exceeds what is left).
        assertEquals(0, status.targetToday)
    }

    @Test
    fun `behind schedule raises today's target by the deficit`() {
        // Pace 3/day, started 10 days ago, watched nothing: the pace
        // line expected 30 by now, so staying on pace means watching
        // the deficit (30) plus today's pace (3) today.
        val status = MarathonMode.status(
            plan(pace = 3, startedOn = "2026-12-03", startWatched = 0),
            series(watched = 0, total = 40),
            LocalDate.parse("2026-12-13"),
        )
        assertEquals(-30, status.paceDelta)
        assertEquals(33, status.targetToday)
    }

    @Test
    fun `ahead of schedule lowers today's target`() {
        // Day 2 (1 day elapsed) at pace 3, already watched 5 of the
        // span: expected 3, delta +2, today only needs 1 more.
        val status = MarathonMode.status(
            plan(pace = 3, startedOn = "2026-12-12", startWatched = 0),
            series(watched = 5, total = 40),
            LocalDate.parse("2026-12-13"),
        )
        assertEquals(2, status.paceDelta)
        assertEquals(1, status.targetToday)
    }

    @Test
    fun `day one with nothing watched yet is on pace`() {
        val today = LocalDate.parse("2026-12-13")
        val status = MarathonMode.status(
            plan(startWatched = 4), series(watched = 4, total = 12), today
        )
        assertEquals(MarathonPaceState.OnPace, status.state)
        assertEquals(0, status.paceDelta)
        assertEquals(0, status.watchedSinceStart)
    }

    @Test
    fun `behind and ahead are measured against elapsed days`() {
        val day4 = LocalDate.parse("2026-12-16") // 3 whole days elapsed at 3/day = 9 expected
        val behind = MarathonMode.status(
            plan(), series(watched = 6, total = 24), day4
        )
        assertEquals(MarathonPaceState.Behind, behind.state)
        assertEquals(-3, behind.paceDelta)

        val ahead = MarathonMode.status(
            plan(), series(watched = 12, total = 24), day4
        )
        assertEquals(MarathonPaceState.Ahead, ahead.state)
        assertEquals(3, ahead.paceDelta)
    }

    @Test
    fun `complete title reports the celebration state`() {
        val today = LocalDate.parse("2026-12-20")
        val status = MarathonMode.status(
            plan(startWatched = 2), series(watched = 12, total = 12), today
        )
        assertEquals(MarathonPaceState.Complete, status.state)
        assertEquals(0, status.remaining)
        assertEquals(0, status.daysLeft)
        assertEquals(10, status.watchedSinceStart)
        assertEquals(1f, status.fraction, 0.001f)
    }

    @Test
    fun `fraction covers only the marathon span`() {
        val today = LocalDate.parse("2026-12-13")
        // Started at 8/12, now 10/12: half of the 4-episode span.
        val status = MarathonMode.status(
            plan(startWatched = 8), series(watched = 10, total = 12), today
        )
        assertEquals(0.5f, status.fraction, 0.001f)
    }

    @Test
    fun `future start date never goes behind`() {
        val today = LocalDate.parse("2026-12-13")
        val status = MarathonMode.status(
            plan(startedOn = "2026-12-25"), series(watched = 0, total = 12), today
        )
        assertEquals(MarathonPaceState.OnPace, status.state)
    }

    @Test
    fun `plan encoding round trips and rejects garbage`() {
        val original = plan(pace = 4, startWatched = 7)
        assertEquals(original, MarathonPlan.decode(original.encode()))
        assertNull(MarathonPlan.decode(null))
        assertNull(MarathonPlan.decode(""))
        assertNull(MarathonPlan.decode("a|3|not-a-date|0"))
        assertNull(MarathonPlan.decode("a|x|2026-12-13|0"))
        // Out-of-range pace is clamped, not rejected.
        assertEquals(MarathonPlan.MAX_PACE, MarathonPlan.decode("a|999|2026-12-13|0")?.pacePerDay)
    }

    @Test
    fun `candidates skip movies dropped and finished, most progressed first`() {
        val items = listOf(
            series(id = "low", title = "Low", watched = 1, total = 12),
            series(id = "high", title = "High", watched = 10, total = 12),
            series(id = "done", title = "Done", watched = 12, total = 12),
            series(id = "drop", title = "Drop", watched = 3, total = 12, status = WatchStatus.Dropped),
            MediaItem(
                id = "film", title = "Film", type = MediaType.Movie,
                status = WatchStatus.PlanToWatch, poster = "", currentEp = 0, totalEp = 1
            )
        )
        val candidates = MarathonMode.candidates(items)
        assertEquals(listOf("high", "low"), candidates.map { it.id })
        assertTrue(candidates.all { it.watchedEpisodes < it.totalEpisodes })
    }
}
