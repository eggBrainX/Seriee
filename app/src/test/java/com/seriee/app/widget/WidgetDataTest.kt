package com.seriee.app.widget

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.random.Random

class WidgetDataTest {

    private val zone: ZoneId = ZoneOffset.UTC

    /** Wednesday 2 Dec 2026, 12:00 UTC. Week = Mon 30 Nov .. Sun 6 Dec 2026. */
    private val now: Long = ts(LocalDate.of(2026, 12, 2))

    private fun ts(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun item(
        id: String,
        status: WatchStatus = WatchStatus.Watching,
        type: MediaType = MediaType.Series,
        seasons: List<Season> = emptyList(),
        currentEp: Int = 0,
        totalEp: Int = 12,
        nextEpisode: Int? = null,
        nextEpisodeSeason: Int? = null,
        nextAirAt: Long? = null,
        releaseDate: Long? = null,
        airing: Boolean = false,
        airingStarted: Boolean = false,
        episodeDurationMin: Int = 0,
        rating: Int = 0,
        shareComment: String = "",
        updatedAt: Long = 0L,
        lastAiredEpisode: Int? = null,
        lastAiredEpisodeSeason: Int? = null,
        lastAiredAt: Long? = null,
    ) = MediaItem(
        id = id,
        title = "Title $id",
        type = type,
        status = status,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
        seasons = seasons,
        nextEpisode = nextEpisode,
        nextEpisodeSeason = nextEpisodeSeason,
        nextAirAt = nextAirAt,
        releaseDate = releaseDate,
        airing = airing,
        airingStarted = airingStarted,
        episodeDurationMin = episodeDurationMin,
        rating = rating,
        shareComment = shareComment,
        updatedAt = updatedAt,
        lastAiredEpisode = lastAiredEpisode,
        lastAiredEpisodeSeason = lastAiredEpisodeSeason,
        lastAiredAt = lastAiredAt,
    )

    private fun event(itemId: String, date: LocalDate, count: Int = 1, episode: Int = 1) =
        WatchEvent(itemId, "Title $itemId", MediaType.Series, 1, episode, count, ts(date))

    // ---------------------------------------------------------------
    // Airing today
    // ---------------------------------------------------------------

    @Test
    fun airingToday_includesOnlyItemsAiringToday() {
        val today = item(
            "a", nextAirAt = ts(LocalDate.of(2026, 12, 2), 9),
            nextEpisode = 10, nextEpisodeSeason = 3,
        )
        val tomorrow = item("b", nextAirAt = ts(LocalDate.of(2026, 12, 3), 9), nextEpisode = 4)
        val noDate = item("c")
        val rows = WidgetData.airingToday(listOf(today, tomorrow, noDate), now, zone)
        assertEquals(1, rows.size)
        assertEquals("a", rows[0].item.id)
        assertEquals(3, rows[0].season)
        assertEquals(10, rows[0].episode)
    }

    @Test
    fun airingToday_excludesInactiveAndWatched() {
        val at = ts(LocalDate.of(2026, 12, 2), 9)
        val done = item("done", status = WatchStatus.Completed, nextAirAt = at, nextEpisode = 5)
        val dropped = item("drop", status = WatchStatus.Dropped, nextAirAt = at, nextEpisode = 5)
        val planned = item("plan", status = WatchStatus.PlanToWatch, nextAirAt = at, nextEpisode = 5)
        val watched = item("seen", nextAirAt = at, nextEpisode = 5, currentEp = 5)
        val active = item("live", nextAirAt = at, nextEpisode = 5, currentEp = 4)
        val rows = WidgetData.airingToday(listOf(done, dropped, planned, watched, active), now, zone)
        assertEquals(listOf("live"), rows.map { it.item.id })
    }

    @Test
    fun airingToday_sortedByAirTime() {
        val late = item("late", nextAirAt = ts(LocalDate.of(2026, 12, 2), 23))
        val early = item("early", nextAirAt = ts(LocalDate.of(2026, 12, 2), 8))
        val rows = WidgetData.airingToday(listOf(late, early), now, zone)
        assertEquals(listOf("early", "late"), rows.map { it.item.id })
    }

    // ---------------------------------------------------------------
    // Tonight
    // ---------------------------------------------------------------

    @Test
    fun tonight_airedUnwatchedFirstThenUpcoming() {
        // now = 12:00; aired rows (oldest first) lead, then upcoming.
        val upcomingLate = item("up-late", nextAirAt = ts(LocalDate.of(2026, 12, 2), 23), nextEpisode = 3)
        val airedLate = item("aired-late", nextAirAt = ts(LocalDate.of(2026, 12, 2), 10), nextEpisode = 3)
        val upcomingEarly = item("up-early", nextAirAt = ts(LocalDate.of(2026, 12, 2), 19), nextEpisode = 3)
        val airedEarly = item("aired-early", nextAirAt = ts(LocalDate.of(2026, 12, 2), 8), nextEpisode = 3)
        val rows = WidgetData.tonight(
            listOf(upcomingLate, airedLate, upcomingEarly, airedEarly), now, zone,
        )
        assertEquals(
            listOf("aired-early", "aired-late", "up-early", "up-late"),
            rows.map { it.item.id },
        )
        assertEquals(listOf(true, true, false, false), rows.map { it.aired })
    }

    @Test
    fun tonight_canMarkWatchedOnlyWhenAiredAndProgressCanAdvance() {
        val aired = item(
            "aired", nextAirAt = ts(LocalDate.of(2026, 12, 2), 9),
            nextEpisode = 5, currentEp = 4,
        )
        val upcoming = item(
            "upcoming", nextAirAt = ts(LocalDate.of(2026, 12, 2), 21),
            nextEpisode = 5, currentEp = 4,
        )
        // Aired today but already at the known total: nothing to advance.
        val atTotal = item(
            "at-total", nextAirAt = ts(LocalDate.of(2026, 12, 2), 9),
            currentEp = 12, totalEp = 12,
        )
        val rows = WidgetData.tonight(listOf(upcoming, atTotal, aired), now, zone)
            .associateBy { it.item.id }
        assertTrue(rows.getValue("aired").canMarkWatched)
        assertEquals(false, rows.getValue("upcoming").canMarkWatched)
        assertTrue(rows.getValue("at-total").aired)
        assertEquals(false, rows.getValue("at-total").canMarkWatched)
    }

    @Test
    fun tonight_excludesInactiveWatchedAndOtherDays() {
        val at = ts(LocalDate.of(2026, 12, 2), 9)
        val done = item("done", status = WatchStatus.Completed, nextAirAt = at, nextEpisode = 5)
        val planned = item("plan", status = WatchStatus.PlanToWatch, nextAirAt = at, nextEpisode = 5)
        val watched = item("seen", nextAirAt = at, nextEpisode = 5, currentEp = 5)
        val tomorrow = item(
            "tomorrow", nextAirAt = ts(LocalDate.of(2026, 12, 3), 9), nextEpisode = 5,
        )
        val onHold = item(
            "hold", status = WatchStatus.OnHold, nextAirAt = at, nextEpisode = 5, currentEp = 4,
        )
        val rows = WidgetData.tonight(listOf(done, planned, watched, tomorrow, onHold), now, zone)
        assertEquals(listOf("hold"), rows.map { it.item.id })
    }

    @Test
    fun tonight_onHoldCanMarkWatchedComingSoonCannot() {
        // The shared +1 receiver advances Watching and resumes OnHold
        // titles (hunt10), so an aired OnHold row offers the button;
        // ComingSoon still must not.
        val at = ts(LocalDate.of(2026, 12, 2), 9)
        val onHold = item(
            "hold", status = WatchStatus.OnHold, nextAirAt = at, nextEpisode = 5, currentEp = 4,
        )
        val comingSoon = item(
            "soon", status = WatchStatus.ComingSoon, nextAirAt = at, nextEpisode = 1, currentEp = 0,
        )
        val rows = WidgetData.tonight(listOf(onHold, comingSoon), now, zone)
            .associateBy { it.item.id }
        assertTrue(rows.getValue("hold").aired)
        assertTrue(rows.getValue("hold").canMarkWatched)
        assertTrue(rows.getValue("soon").aired)
        assertEquals(false, rows.getValue("soon").canMarkWatched)
    }

    @Test
    fun tonight_includesRefreshedJustAiredEpisode() {
        // After an airing refresh nextAirAt points at the NEXT episode;
        // the just-aired one survives only in lastAired*. Tonight must
        // still surface it, aired and markable, with its own season/ep.
        val refreshed = item(
            "live",
            nextAirAt = ts(LocalDate.of(2026, 12, 9), 20),
            nextEpisode = 6,
            currentEp = 4,
            lastAiredEpisode = 5,
            lastAiredEpisodeSeason = 2,
            lastAiredAt = ts(LocalDate.of(2026, 12, 2), 9),
        )
        val rows = WidgetData.tonight(listOf(refreshed), now, zone)
        assertEquals(1, rows.size)
        val row = rows.single()
        assertTrue(row.aired)
        assertEquals(2, row.season)
        assertEquals(5, row.episode)
        assertTrue(row.canMarkWatched)
    }

    @Test
    fun tonight_refreshedAlreadyWatchedNotIncluded() {
        val refreshed = item(
            "seen",
            nextAirAt = ts(LocalDate.of(2026, 12, 9), 20),
            nextEpisode = 6,
            currentEp = 5,
            lastAiredEpisode = 5,
            lastAiredAt = ts(LocalDate.of(2026, 12, 2), 9),
        )
        val rows = WidgetData.tonight(listOf(refreshed), now, zone)
        assertTrue(rows.isEmpty())
    }

    // ---------------------------------------------------------------
    // Countdown
    // ---------------------------------------------------------------

    @Test
    fun countdown_picksSoonestFutureDate() {
        val byRelease = item(
            "a", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 12, 20)),
        )
        val byAir = item(
            "b", airing = true, airingStarted = false,
            nextAirAt = ts(LocalDate.of(2026, 12, 10)),
        )
        val past = item(
            "c", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 11, 1)),
        )
        val result = WidgetData.countdown(listOf(byRelease, byAir, past), now, zone)
        assertEquals("b", result?.item?.id)
        assertEquals(8L, result?.daysLeft)
    }

    @Test
    fun countdown_nullWhenNothingUpcoming() {
        assertNull(WidgetData.countdown(listOf(item("a")), now, zone))
        assertNull(WidgetData.countdown(emptyList(), now, zone))
    }

    @Test
    fun countdown_pinnedTitleWinsOverSoonest() {
        val soonest = item(
            "soon", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 12, 5)),
        )
        // A Plan to Watch film is not an automatic candidate, but pinning it
        // is exactly the picker use case.
        val pinnedFilm = item(
            "film", status = WatchStatus.PlanToWatch, type = MediaType.Movie,
            releaseDate = ts(LocalDate.of(2026, 12, 25), 18),
        )
        val result = WidgetData.countdown(listOf(soonest, pinnedFilm), now, zone, pinnedId = "film")
        assertEquals("film", result?.item?.id)
        assertEquals(true, result?.pinned)
        assertEquals(23L, result?.daysLeft)
        assertEquals(6L, result?.hoursLeft)
    }

    @Test
    fun countdown_stalePinFallsBackToSoonest() {
        val soonest = item(
            "soon", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 12, 5)),
        )
        val releasedPin = item(
            "old", status = WatchStatus.PlanToWatch, type = MediaType.Movie,
            releaseDate = ts(LocalDate.of(2026, 11, 20)),
        )
        val released = WidgetData.countdown(listOf(soonest, releasedPin), now, zone, pinnedId = "old")
        assertEquals("soon", released?.item?.id)
        assertEquals(false, released?.pinned)
        val deleted = WidgetData.countdown(listOf(soonest), now, zone, pinnedId = "gone")
        assertEquals("soon", deleted?.item?.id)
    }

    @Test
    fun countdown_hoursLeftUnderADay() {
        val tonight = item(
            "a", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 12, 2), 17),
        )
        val result = WidgetData.countdown(listOf(tonight), now, zone)
        assertEquals(0L, result?.daysLeft)
        assertEquals(5L, result?.hoursLeft)
    }

    @Test
    fun countdown_hoursDecomposeAcrossMidnight() {
        // 23:00 -> tomorrow 01:00 is 2 hours away, not "1 day, 0 hours":
        // calendar-day diffs mixed with 24h remainders clamped to 0.
        val tonight = item(
            "a", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 12, 3), 1),
        )
        val lateNow = ts(LocalDate.of(2026, 12, 2), 23)
        val result = WidgetData.countdown(listOf(tonight), lateNow, zone)
        assertEquals(0L, result?.daysLeft)
        assertEquals(2L, result?.hoursLeft)
    }

    @Test
    fun countdown_completedPinFallsBackToSoonest() {
        val soonest = item(
            "soon", status = WatchStatus.ComingSoon,
            releaseDate = ts(LocalDate.of(2026, 12, 5)),
        )
        val donePin = item(
            "done", status = WatchStatus.Completed,
            nextAirAt = ts(LocalDate.of(2026, 12, 4), 20),
        )
        val result = WidgetData.countdown(listOf(soonest, donePin), now, zone, pinnedId = "done")
        assertEquals("soon", result?.item?.id)
        assertEquals(false, result?.pinned)
    }

    @Test
    fun countdownCandidates_wideNetSortedSoonestFirst() {
        val film = item(
            "film", status = WatchStatus.PlanToWatch, type = MediaType.Movie,
            releaseDate = ts(LocalDate.of(2026, 12, 25)),
        )
        val nextSeason = item(
            "show", status = WatchStatus.Watching,
            nextAirAt = ts(LocalDate.of(2027, 1, 10)), nextEpisodeSeason = 2,
        )
        val done = item(
            "done", status = WatchStatus.Completed,
            releaseDate = ts(LocalDate.of(2026, 12, 10)),
        )
        val dropped = item(
            "drop", status = WatchStatus.Dropped,
            releaseDate = ts(LocalDate.of(2026, 12, 9)),
        )
        val noDate = item("none", status = WatchStatus.PlanToWatch)
        val result = WidgetData.countdownCandidates(listOf(nextSeason, done, film, dropped, noDate), now)
        assertEquals(listOf("film", "show"), result.map { it.item.id })
    }

    // ---------------------------------------------------------------
    // Weekly stats + streak
    // ---------------------------------------------------------------

    @Test
    fun weeklyStats_countsEpisodesMinutesAndDailyBars() {
        val long = item("long", episodeDurationMin = 45)
        val plain = item("plain")
        val history = listOf(
            event("long", LocalDate.of(2026, 11, 30), count = 2), // Monday
            event("plain", LocalDate.of(2026, 12, 2), count = 1), // Wednesday (today)
            event("plain", LocalDate.of(2026, 11, 29), count = 5), // previous week: ignored
        )
        val stats = WidgetData.weeklyStats(
            listOf(long, plain), history, now, streakDays = 4, zone = zone,
            firstDay = java.time.DayOfWeek.MONDAY,
        )
        assertEquals(4, stats.streakDays)
        assertEquals(3, stats.totalEpisodes)
        assertEquals(2 * 45 + 24, stats.estimatedMinutes) // unknown duration falls back to 24
        assertEquals(listOf(2, 0, 1, 0, 0, 0, 0), stats.dailyCounts)
    }

    @Test
    fun weeklyStats_streakIsThePersistedValueNotDerivedFromHistory() {
        // Three consecutive days would derive a streak of 3 from history,
        // but the persisted streak is what the app shows — the widget must
        // show the same number (issue #107).
        val history = listOf(
            event("a", LocalDate.of(2026, 11, 30)),
            event("a", LocalDate.of(2026, 12, 1)),
            event("a", LocalDate.of(2026, 12, 2)),
        )
        val stats = WidgetData.weeklyStats(emptyList(), history, now, streakDays = 8, zone = zone)
        assertEquals(8, stats.streakDays)
    }

    @Test
    fun weeklyStats_streakSurvivesClearedHistory() {
        // Clearing the history empties it without touching the persisted
        // streak; the widget must keep showing the streak afterwards.
        val stats = WidgetData.weeklyStats(emptyList(), emptyList(), now, streakDays = 6, zone = zone)
        assertEquals(6, stats.streakDays)
    }

    @Test
    fun weeklyStats_streakZeroWhenPersistedStreakIsZero() {
        // History alone never invents a streak the app does not have.
        val history = listOf(
            event("a", LocalDate.of(2026, 12, 1)),
            event("a", LocalDate.of(2026, 12, 2)),
        )
        val stats = WidgetData.weeklyStats(emptyList(), history, now, streakDays = 0, zone = zone)
        assertEquals(0, stats.streakDays)
    }

    // ---------------------------------------------------------------
    // Random pick / continue watching
    // ---------------------------------------------------------------

    @Test
    fun randomPick_returnsOnlyPlanToWatch() {
        val items = listOf(
            item("w", status = WatchStatus.Watching),
            item("p", status = WatchStatus.PlanToWatch),
        )
        assertEquals("p", WidgetData.randomPick(items, Random(42))?.id)
        assertNull(WidgetData.randomPick(listOf(item("w")), Random(42)))
    }

    @Test
    fun randomPick_excludeIdRemovesCurrentPickForReroll() {
        val items = listOf(
            item("a", status = WatchStatus.PlanToWatch),
            item("b", status = WatchStatus.PlanToWatch),
        )
        // Excluding the only other candidate leaves a single different pick.
        assertEquals("b", WidgetData.randomPick(items, Random(42), excludeId = "a")?.id)
        // Excluding everything yields null (caller falls back), never re-picks excluded.
        assertNull(WidgetData.randomPick(listOf(item("a", status = WatchStatus.PlanToWatch)), Random(42), excludeId = "a"))
    }

    @Test
    fun continueWatching_prefersLatestActivity() {
        val stale = item(
            "stale", updatedAt = ts(LocalDate.of(2026, 12, 1)),
            seasons = listOf(Season(1, currentEp = 3, totalEp = 12)),
        )
        val active = item(
            "active", updatedAt = ts(LocalDate.of(2026, 11, 20)),
            seasons = listOf(Season(1, currentEp = 5, totalEp = 12)),
        )
        val untouched = item("new", updatedAt = ts(LocalDate.of(2026, 12, 2)))
        val history = listOf(event("active", LocalDate.of(2026, 12, 2)))
        val result = WidgetData.continueWatching(listOf(stale, active, untouched), history)
        assertEquals("active", result?.id)
    }

    // ---------------------------------------------------------------
    // Catch-up
    // ---------------------------------------------------------------

    private fun catchUpItem(
        id: String,
        airAt: Long?,
        watchedInSeason: Int,
        nextEpisode: Int? = 8,
        status: WatchStatus = WatchStatus.Watching,
    ) = item(
        id,
        status = status,
        seasons = listOf(Season(1, currentEp = watchedInSeason, totalEp = 12)),
        nextEpisode = nextEpisode,
        nextEpisodeSeason = 1,
        nextAirAt = airAt,
    )

    @Test
    fun catchUp_includesRecentlyAiredUnwatched() {
        val due = catchUpItem("due", airAt = now - 3 * 86_400_000L, watchedInSeason = 7)
        assertEquals(listOf("due"), WidgetData.catchUp(listOf(due), now).map { it.id })
    }

    @Test
    fun catchUp_excludesOldAlreadyWatchedAndNonWatching() {
        val old = catchUpItem("old", airAt = now - 8 * 86_400_000L, watchedInSeason = 7)
        val watched = catchUpItem("watched", airAt = now - 1 * 86_400_000L, watchedInSeason = 8)
        val planned = catchUpItem(
            "planned", airAt = now - 1 * 86_400_000L, watchedInSeason = 7,
            status = WatchStatus.PlanToWatch,
        )
        val future = catchUpItem("future", airAt = now + 86_400_000L, watchedInSeason = 7)
        assertTrue(WidgetData.catchUp(listOf(old, watched, planned, future), now).isEmpty())
    }

    @Test
    fun catchUp_findsRecentlyAiredUnwatchedWhenNextAiringHasAdvanced() {
        // Refreshed production data: the just-aired episode is no longer in
        // nextAirAt; nextAirAt points at the *next* scheduled episode.
        val item = catchUpItem("due", airAt = now + 5 * 86_400_000L, watchedInSeason = 7, nextEpisode = 9)
            .copy(
                lastAiredEpisode = 8,
                lastAiredEpisodeSeason = 1,
                lastAiredAt = now - 2 * 86_400_000L,
            )
        assertEquals(listOf("due"), WidgetData.catchUp(listOf(item), now).map { it.id })
    }

    @Test
    fun catchUp_doesNotAttributeNextScheduledEpisodeToCatchUpWindow() {
        // No last-aired evidence: a future next airing must not count as aired.
        val item = catchUpItem("upcoming", airAt = now + 86_400_000L, watchedInSeason = 8, nextEpisode = 9)
        assertTrue(WidgetData.catchUp(listOf(item), now).isEmpty())
    }

    @Test
    fun catchUp_excludesAlreadyWatchedLastAiredEpisode() {
        val item = catchUpItem("watched", airAt = now + 5 * 86_400_000L, watchedInSeason = 8, nextEpisode = 9)
            .copy(lastAiredEpisode = 8, lastAiredEpisodeSeason = 1, lastAiredAt = now - 86_400_000L)
        assertTrue(WidgetData.catchUp(listOf(item), now).isEmpty())
    }

    @Test
    fun catchUp_excludesLastAiredOlderThanWeek() {
        val item = catchUpItem("old", airAt = null, watchedInSeason = 7)
            .copy(lastAiredEpisode = 8, lastAiredEpisodeSeason = 1, lastAiredAt = now - 8 * 86_400_000L)
        assertTrue(WidgetData.catchUp(listOf(item), now).isEmpty())
    }

    @Test
    fun catchUp_excludesLastAiredNotYetAired() {
        val item = catchUpItem("future", airAt = null, watchedInSeason = 7)
            .copy(lastAiredEpisode = 8, lastAiredEpisodeSeason = 1, lastAiredAt = now + 86_400_000L)
        assertTrue(WidgetData.catchUp(listOf(item), now).isEmpty())
    }

    @Test
    fun catchUp_ordersByMostRecentlyAired() {
        val a = catchUpItem("a", airAt = null, watchedInSeason = 7)
            .copy(lastAiredEpisode = 8, lastAiredEpisodeSeason = 1, lastAiredAt = now - 3 * 86_400_000L)
        val b = catchUpItem("b", airAt = null, watchedInSeason = 7)
            .copy(lastAiredEpisode = 8, lastAiredEpisodeSeason = 1, lastAiredAt = now - 1 * 86_400_000L)
        assertEquals(listOf("b", "a"), WidgetData.catchUp(listOf(a, b), now).map { it.id })
    }

    // ---------------------------------------------------------------
    // Backlog + goal
    // ---------------------------------------------------------------

    @Test
    fun backlog_sumsPlanToWatch() {
        val series = item(
            "s", status = WatchStatus.PlanToWatch,
            seasons = listOf(Season(1, currentEp = 0, totalEp = 12)),
        )
        val movie = item("m", status = WatchStatus.PlanToWatch, type = MediaType.Movie, totalEp = 1)
        val watching = item("w", status = WatchStatus.Watching)
        val backlog = WidgetData.backlog(listOf(series, movie, watching))
        assertEquals(2, backlog.titles)
        assertEquals(13, backlog.unwatchedEpisodes)
        assertEquals(13 * 24, backlog.estimatedMinutes)
        assertEquals(5, backlog.estimatedHours)
        assertEquals(1, backlog.evenings)
    }

    @Test
    fun goalProgress_percentAndRemaining() {
        val history = (1..6).map { event("a", LocalDate.of(2026, 11, 30)) }
        val half = WidgetData.goalProgress(history, goal = 12, now = now, zone = zone)
        assertEquals(6, half.done)
        assertEquals(50, half.percent)
        assertEquals(6, half.remaining)

        val many = (1..15).map { event("a", LocalDate.of(2026, 12, 1)) }
        val over = WidgetData.goalProgress(many, goal = 12, now = now, zone = zone)
        assertEquals(100, over.percent)
        assertEquals(0, over.remaining)
    }

    // ---------------------------------------------------------------
    // On this day
    // ---------------------------------------------------------------

    @Test
    fun onThisDay_prefersOldestAnniversaryWithExistingItem() {
        val items = listOf(item("a"), item("b"))
        val history = listOf(
            event("a", LocalDate.of(2025, 12, 2)),
            event("b", LocalDate.of(2024, 12, 2)),
            event("gone", LocalDate.of(2023, 12, 2)),
            event("a", LocalDate.of(2026, 6, 15)),
        )
        val result = WidgetData.onThisDay(items, history, now, zone)
        assertEquals("b", result?.event?.itemId)
        assertEquals(2, result?.yearsAgo)
        assertEquals(false, result?.isFirstWatch)
    }

    @Test
    fun onThisDay_fallsBackToFirstLoggedWatch() {
        val history = listOf(
            event("a", LocalDate.of(2026, 6, 15)),
            event("a", LocalDate.of(2026, 1, 10)),
        )
        val result = WidgetData.onThisDay(listOf(item("a")), history, now, zone)
        assertEquals(true, result?.isFirstWatch)
        assertEquals(ts(LocalDate.of(2026, 1, 10)), result?.event?.watchedAt)
        assertNull(WidgetData.onThisDay(emptyList(), emptyList(), now, zone))
    }

    // ---------------------------------------------------------------
    // Poster wall + calendar
    // ---------------------------------------------------------------

    @Test
    fun posterWall_distinctExistingInWatchOrder() {
        val items = listOf(item("a"), item("b"), item("c"))
        val history = listOf(
            event("b", LocalDate.of(2026, 12, 2)),
            event("gone", LocalDate.of(2026, 12, 1)),
            event("a", LocalDate.of(2026, 11, 30)),
            event("b", LocalDate.of(2026, 11, 29)),
            event("c", LocalDate.of(2026, 11, 28)),
        )
        assertEquals(listOf("b", "a", "c"), WidgetData.posterWall(items, history).map { it.id })
    }

    @Test
    fun calendarMonth_december2026() {
        val airing = item("a", nextAirAt = ts(LocalDate.of(2026, 12, 5)))
        val otherMonth = item("b", nextAirAt = ts(LocalDate.of(2027, 1, 5)))
        val month = WidgetData.calendarMonth(listOf(airing, otherMonth), now, zone, java.time.DayOfWeek.MONDAY)
        assertEquals(2026, month.year)
        assertEquals(12, month.month)
        assertEquals(31, month.daysInMonth)
        assertEquals(1, month.startOffset) // 1 Dec 2026 is a Tuesday (Monday-first column 1)
        assertEquals(2, month.todayDay)
        assertEquals(setOf(5), month.airingDays)
    }

    // ---------------------------------------------------------------
    // App lock redaction (issue #102)
    // ---------------------------------------------------------------

    @Test
    fun appLockEnabled_hidesItemsAndHistoryFromWidgets() {
        val items = listOf(item("a"), item("b"))
        val history = listOf(event("a", LocalDate.of(2026, 12, 2)))
        assertTrue(WidgetData.visibleItems(items, appLockEnabled = true).isEmpty())
        assertTrue(WidgetData.visibleHistory(history, appLockEnabled = true).isEmpty())
    }

    @Test
    fun appLockDisabled_passesItemsAndHistoryThrough() {
        val items = listOf(item("a"), item("b"))
        val history = listOf(event("a", LocalDate.of(2026, 12, 2)))
        assertEquals(items, WidgetData.visibleItems(items, appLockEnabled = false))
        assertEquals(history, WidgetData.visibleHistory(history, appLockEnabled = false))
    }

    @Test
    fun appLockEnabled_derivedWidgetContentCollapses() {
        val items = listOf(item("a", currentEp = 3, updatedAt = now))
        val history = listOf(
            event("a", LocalDate.of(2026, 12, 2)),
            event("a", LocalDate.of(2026, 12, 1)),
        )
        // Sanity: unlocked, the same data produces real widget content.
        assertEquals("a", WidgetData.continueWatching(items, history)?.id)
        assertEquals(2, WidgetData.weeklyStats(items, history, now, streakDays = 2, zone = zone).streakDays)

        val lockedItems = WidgetData.visibleItems(items, appLockEnabled = true)
        val lockedHistory = WidgetData.visibleHistory(history, appLockEnabled = true)
        assertNull(WidgetData.continueWatching(lockedItems, lockedHistory))
        assertTrue(WidgetData.posterWall(lockedItems, lockedHistory).isEmpty())
        assertNull(WidgetData.onThisDay(lockedItems, lockedHistory, now, zone))
        val stats = WidgetData.weeklyStats(lockedItems, lockedHistory, now, streakDays = 0, zone = zone)
        assertEquals(0, stats.totalEpisodes)
        assertEquals(0, stats.streakDays)
    }

    @Test
    fun nextEpisodeLabel_crossesSeasonBoundary() {
        val item = item(
            "x",
            seasons = listOf(
                Season(number = 1, currentEp = 12, totalEp = 12),
                Season(number = 2, currentEp = 0, totalEp = 10),
            ),
        ).copy(season = 1)
        assertEquals(2 to 1, WidgetData.nextEpisodeLabel(item))
    }

    @Test
    fun onThisDay_feb29ObservedOnFeb28InNonLeapYears() {
        val leapEvent = WatchEvent(
            "a", "Title a", MediaType.Series, 1, 1, 1,
            ts(LocalDate.of(2024, 2, 29)),
        )
        val result = WidgetData.onThisDay(
            listOf(item("a")), listOf(leapEvent), ts(LocalDate.of(2026, 2, 28)), zone,
        )
        assertEquals(2, result?.yearsAgo)
        assertEquals(false, result?.isFirstWatch)
    }
}
