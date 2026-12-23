package com.seriee.app

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.ui.ProgressBadgeKind
import com.seriee.app.ui.ProgressQuickFilter
import com.seriee.app.ui.ProgressSection
import com.seriee.app.ui.calendarDaysUntil
import com.seriee.app.ui.ProgressSwipeAction
import com.seriee.app.ui.canMarkNextEpisode
import com.seriee.app.ui.canSnoozeProgress
import com.seriee.app.ui.completesSeasonOnIncrement
import com.seriee.app.ui.inDragOrder
import com.seriee.app.ui.matchesQuickFilter
import com.seriee.app.ui.newTodayCount
import com.seriee.app.ui.nextEpisodePosition
import com.seriee.app.ui.orderedDayGroups
import com.seriee.app.ui.pickProgressHero
import com.seriee.app.ui.progressBadgeKind
import com.seriee.app.ui.progressDotCount
import com.seriee.app.ui.progressRenderGroups
import com.seriee.app.ui.progressSectionOf
import com.seriee.app.ui.progressSwipeAction
import com.seriee.app.ui.LibraryFilter
import com.seriee.app.ui.progressFilterChoiceFor
import com.seriee.app.ui.progressFilterChoices
import com.seriee.app.ui.progressSectionOf
import com.seriee.app.ui.showProgressStatChips
import com.seriee.app.ui.remainingMinutes
import com.seriee.app.ui.snoozeUntilTomorrow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ProgressRedesignTest {
    private fun item(
        current: Int = 0,
        total: Int = 8,
        lastAiredAt: Long? = null,
        nextAirAt: Long? = null,
        status: WatchStatus = WatchStatus.Watching,
        id: String = "x",
        seasons: List<Season> = emptyList(),
        airing: Boolean = false,
        nextEpisode: Int? = null,
        nextEpisodeSeason: Int? = null,
        lastAiredEpisode: Int? = null,
        lastAiredEpisodeSeason: Int? = null,
        type: MediaType = MediaType.Series,
        duration: Int = 45
    ) = MediaItem(
        id = id, title = "Glass Garden", type = type,
        status = status, poster = "", currentEp = current,
        totalEp = total, lastAiredAt = lastAiredAt, nextAirAt = nextAirAt,
        seasons = seasons, airing = airing, nextEpisode = nextEpisode,
        nextEpisodeSeason = nextEpisodeSeason, lastAiredEpisode = lastAiredEpisode,
        lastAiredEpisodeSeason = lastAiredEpisodeSeason,
        episodeDurationMin = duration
    )

    private val zone = ZoneId.systemDefault()
    private val noon = LocalDateTime.of(2026, 12, 22, 12, 0)
        .atZone(zone).toInstant().toEpochMilli()
    private val day = 86_400_000L

    @Test fun sectionTonightWhenAiredToday() {
        val aired = item(
            2, lastAiredAt = noon - 3_600_000, airing = true,
            lastAiredEpisode = 3, lastAiredEpisodeSeason = 1,
            nextEpisode = 4, nextEpisodeSeason = 1, nextAirAt = noon + 7 * day
        )
        assertEquals(ProgressSection.Tonight, progressSectionOf(aired, noon, zone))
        // Already watched that episode: not Tonight.
        assertEquals(
            ProgressSection.Watching,
            progressSectionOf(aired.copy(currentEp = 3), noon, zone)
        )
    }

    @Test fun sectionWatchingAndNotStarted() {
        assertEquals(ProgressSection.Watching, progressSectionOf(item(2), noon))
        assertEquals(ProgressSection.NotStarted, progressSectionOf(item(0), noon))
    }

    @Test fun sectionsAreStatusAware() {
        assertEquals(
            ProgressSection.FinishedPaused,
            progressSectionOf(item(8, status = WatchStatus.Completed, lastAiredAt = noon), noon)
        )
        assertEquals(
            ProgressSection.FinishedPaused,
            progressSectionOf(item(3, status = WatchStatus.Dropped), noon)
        )
        assertEquals(
            ProgressSection.FinishedPaused,
            progressSectionOf(item(3, status = WatchStatus.OnHold), noon)
        )
        // Finished by progress but status not yet Completed.
        assertEquals(ProgressSection.FinishedPaused, progressSectionOf(item(8), noon))
        assertEquals(
            ProgressSection.NotStarted,
            progressSectionOf(item(0, status = WatchStatus.ComingSoon), noon)
        )
    }

    @Test fun quickFilters() {
        assertTrue(item(7).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertFalse(item(2).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        // 1-of-3 has 2 left but is not almost done; 22-of-24 is.
        assertFalse(item(1, total = 3).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertTrue(item(22, total = 24).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertFalse(item(0, total = 2).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertTrue(item(1, total = 2).matchesQuickFilter(ProgressQuickFilter.AlmostDone, noon))
        assertTrue(item(0).matchesQuickFilter(ProgressQuickFilter.NotStarted, noon))
        assertFalse(
            item(0, status = WatchStatus.ComingSoon)
                .matchesQuickFilter(ProgressQuickFilter.NotStarted, noon)
        )
        assertFalse(
            item(0, status = WatchStatus.Dropped)
                .matchesQuickFilter(ProgressQuickFilter.NotStarted, noon)
        )
    }

    @Test fun newEpisodeFilterNeedsUnwatchedAiredEpisode() {
        val aired = item(
            2, lastAiredAt = noon - day, airing = true,
            lastAiredEpisode = 3, lastAiredEpisodeSeason = 1,
            nextEpisode = 4, nextEpisodeSeason = 1, nextAirAt = noon + 6 * day
        )
        assertTrue(aired.matchesQuickFilter(ProgressQuickFilter.NewEpisode, noon))
        assertFalse(
            aired.copy(currentEp = 3).matchesQuickFilter(ProgressQuickFilter.NewEpisode, noon)
        )
        assertFalse(
            aired.copy(status = WatchStatus.Dropped)
                .matchesQuickFilter(ProgressQuickFilter.NewEpisode, noon)
        )
    }

    @Test fun remainingUsesRealDuration() {
        assertEquals(135, remainingMinutes(item(5), noon))
        assertEquals(0, remainingMinutes(item(8), noon))
    }

    @Test fun remainingCountsOnlyAiredEpisodes() {
        // S1 done, S2 has 2 of 12 aired and 2 watched: nothing to watch now.
        val multi = item(
            seasons = listOf(Season(1, 8, 8), Season(2, 2, 12)),
            airing = true, nextEpisode = 3, nextEpisodeSeason = 2,
            nextAirAt = noon + 3 * day, lastAiredEpisode = 2, lastAiredEpisodeSeason = 2
        )
        assertEquals(0, remainingMinutes(multi, noon))
        // Unwatched movie with unknown runtime invents nothing.
        assertEquals(
            0,
            remainingMinutes(item(type = MediaType.Movie, duration = 0), noon)
        )
        assertEquals(
            110,
            remainingMinutes(item(type = MediaType.Movie, duration = 110), noon)
        )
    }

    @Test fun heroLabelUsesSeasonNumbering() {
        val multi = item(seasons = listOf(Season(1, 8, 8), Season(2, 2, 12)))
        val next = nextEpisodePosition(multi, noon)!!
        assertEquals(2, next.season)
        assertEquals(3, next.episode)
        assertEquals(12, next.seasonTotal)
        assertTrue(next.aired)
        assertNull(nextEpisodePosition(item(8), noon))
    }

    @Test fun heroPickSkipsDroppedAndFutureHistory() {
        val dropped = item(3, id = "d", status = WatchStatus.Dropped)
        val watching = item(3, id = "w")
        val history = listOf(
            WatchEvent("d", "Glass Garden", MediaType.Series, 1, 3, 1, noon + day),
            WatchEvent("w", "Glass Garden", MediaType.Series, 1, 3, 1, noon - day)
        )
        assertEquals("w", pickProgressHero(listOf(dropped, watching), history, noon)?.id)
        assertNull(pickProgressHero(listOf(dropped), history, noon))
    }

    @Test fun snoozeEndsAtTomorrowMidnight() {
        val late = LocalDateTime.of(2026, 12, 22, 23, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val until = snoozeUntilTomorrow(late, zone)
        assertEquals(
            LocalDateTime.of(2026, 12, 23, 0, 0).atZone(zone).toInstant().toEpochMilli(),
            until
        )
    }

    @Test fun countdownUsesCalendarDays() {
        assertEquals(0, calendarDaysUntil(noon + 3_600_000, noon, zone))
        // 13 hours later is tomorrow on the calendar.
        val late = LocalDateTime.of(2026, 12, 22, 23, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(1, calendarDaysUntil(late + 13 * 3_600_000, late, zone))
        assertNull(calendarDaysUntil(noon - 1, noon, zone))
    }

    @Test fun dayGroupsAreChronologicalWithUndatedLast() {
        val a = item(1, id = "a", nextAirAt = noon + 5 * day)
        val b = item(1, id = "b", nextAirAt = noon + day)
        val c = item(1, id = "c", nextAirAt = null)
        val stale = item(1, id = "s", nextAirAt = noon - day)
        val groups = orderedDayGroups(listOf(a, c, stale, b), noon, zone)
        assertEquals(listOf("b", "a"), groups.take(2).map { it.second.single().id })
        assertNull(groups.last().first)
        assertEquals(setOf("c", "s"), groups.last().second.map { it.id }.toSet())
    }

    @Test fun badgeGuardsAndPriority() {
        // Unwatched movie / completed: no Finale badge.
        assertNull(progressBadgeKind(item(0, total = 1), noon))
        assertNull(
            progressBadgeKind(item(8, status = WatchStatus.Completed), noon)
        )
        assertEquals(ProgressBadgeKind.Finale, progressBadgeKind(item(7), noon))
        // Far-future premiere is not a hiatus for a not-started title.
        assertNull(progressBadgeKind(item(0, nextAirAt = noon + 60 * day), noon))
    }

    @Test fun confettiOnSeasonFinishNotOnlySeriesFinish() {
        val multi = item(seasons = listOf(Season(1, 7, 8), Season(2, 0, 12)))
        assertTrue(completesSeasonOnIncrement(multi, noon))
        assertFalse(completesSeasonOnIncrement(item(3), noon))
        assertTrue(completesSeasonOnIncrement(item(7), noon))
    }

    @Test fun newTodayExcludesCompletedAndWatched() {
        val aired = item(
            2, id = "a", lastAiredAt = noon - 3_600_000, airing = true,
            lastAiredEpisode = 3, lastAiredEpisodeSeason = 1,
            nextEpisode = 4, nextEpisodeSeason = 1, nextAirAt = noon + 7 * day
        )
        val done = aired.copy(id = "b", status = WatchStatus.Completed)
        val watched = aired.copy(id = "c", currentEp = 3)
        assertEquals(1, newTodayCount(listOf(aired, done, watched), noon, zone))
    }

    // hunt8 H1/H2: hero and swipe share the stepper gate.
    @Test fun markNextGateRespectsLockStatusAndCompletion() {
        assertTrue(canMarkNextEpisode(item(2), progressLocked = false, noon))
        assertFalse(canMarkNextEpisode(item(2), progressLocked = true, noon))
        assertFalse(canMarkNextEpisode(item(8), progressLocked = false, noon))
        assertFalse(
            canMarkNextEpisode(
                item(0, status = WatchStatus.ComingSoon), progressLocked = false, noon
            )
        )
    }

    @Test fun snoozeGateRespectsLockAndStatus() {
        assertTrue(canSnoozeProgress(item(2), progressLocked = false))
        assertFalse(canSnoozeProgress(item(2), progressLocked = true))
        assertFalse(canSnoozeProgress(item(8, status = WatchStatus.Completed), false))
        assertFalse(canSnoozeProgress(item(0, status = WatchStatus.ComingSoon), false))
    }

    @Test fun swipeActionThresholdAndGates() {
        val threshold = 200f
        assertEquals(
            ProgressSwipeAction.MarkNext,
            progressSwipeAction(201f, threshold, canMarkNext = true, canSnooze = true)
        )
        assertEquals(
            ProgressSwipeAction.Snooze,
            progressSwipeAction(-201f, threshold, canMarkNext = true, canSnooze = true)
        )
        // Under threshold, and gated directions, do nothing.
        assertEquals(
            ProgressSwipeAction.None,
            progressSwipeAction(200f, threshold, canMarkNext = true, canSnooze = true)
        )
        assertEquals(
            ProgressSwipeAction.None,
            progressSwipeAction(400f, threshold, canMarkNext = false, canSnooze = true)
        )
        assertEquals(
            ProgressSwipeAction.None,
            progressSwipeAction(-400f, threshold, canMarkNext = true, canSnooze = false)
        )
    }

    // hunt8 H5: dots scale to the available column instead of overflowing.
    @Test fun dotCountFitsAvailableWidth() {
        assertEquals(13, progressDotCount(totalEpisodes = 24, availableWidthDp = 146))
        assertEquals(8, progressDotCount(totalEpisodes = 8, availableWidthDp = 400))
        assertEquals(24, progressDotCount(totalEpisodes = 100, availableWidthDp = 400))
        assertEquals(1, progressDotCount(totalEpisodes = 24, availableWidthDp = 0))
    }

    // hunt8 H3: order inside groups, weekday order, flat Smart Order.
    @Test fun renderGroupsPreserveManualOrderAndSortDays() {
        val day = 86_400_000L
        // 2026-12-22 is a Tuesday: +1d Wed, +6d Mon.
        val wed = item(2, nextAirAt = noon + day, id = "wed")
        val monA = item(2, nextAirAt = noon + 6 * day, id = "monA")
        val monB = item(3, nextAirAt = noon + 6 * day, id = "monB")
        val undated = item(2, id = "undated")
        val tonightB = item(2, lastAiredAt = noon - 3_600_000, id = "tonightB")
        val tonightA = item(2, lastAiredAt = noon - 7_200_000, id = "tonightA")
        val displayed = listOf(wed, tonightB, monB, undated, tonightA, monA)
        val groups = progressRenderGroups(
            displayed, heroId = null, heroSection = null, now = noon,
            showNotStarted = false, showFinishedPaused = false,
            quickFilter = ProgressQuickFilter.All, smartOrder = false
        )
        assertEquals(
            listOf("tonightB", "tonightA"),
            groups.first { it.section == ProgressSection.Tonight }.items.map { it.id }
        )
        val watching = groups.filter { it.section == ProgressSection.Watching }
        // Dated groups are chronological (Wed before the following
        // Monday), undated last with its own header (hunt8 M2).
        assertEquals(
            listOf(listOf("wed"), listOf("monB", "monA"), listOf("undated")),
            watching.map { group -> group.items.map { it.id } }
        )
        assertTrue(watching.first().showSectionHeader)
        assertTrue(watching.last().showDayHeader)
        assertNull(watching.last().day)
        assertEquals(4, watching.first().sectionCount)
    }

    @Test fun renderGroupsSmartOrderIsFlatAndHeroExcluded() {
        val a = item(0, id = "a")
        val b = item(2, lastAiredAt = noon, id = "b")
        val hero = item(3, id = "hero")
        val groups = progressRenderGroups(
            listOf(a, hero, b), heroId = "hero", heroSection = null, now = noon,
            showNotStarted = false, showFinishedPaused = false,
            quickFilter = ProgressQuickFilter.All, smartOrder = true
        )
        assertEquals(1, groups.size)
        assertEquals(listOf("a", "b"), groups.single().items.map { it.id })
        assertFalse(groups.single().showSectionHeader)
    }

    @Test fun renderGroupsHiddenNotStartedIsHeaderOnly() {
        val watching = item(2, id = "w")
        val notStarted = item(0, id = "n")
        val groups = progressRenderGroups(
            listOf(watching, notStarted), heroId = null, heroSection = null, now = noon,
            showNotStarted = false, showFinishedPaused = false,
            quickFilter = ProgressQuickFilter.All, smartOrder = false
        )
        val hidden = groups.first { it.section == ProgressSection.NotStarted }
        assertTrue(hidden.items.isEmpty())
        assertTrue(hidden.showSectionHeader)
        assertEquals(1, hidden.sectionCount)
    }

    // hunt8 H3: a group-only drag order refills that group's slots only.
    @Test fun inDragOrderSubsetKeepsOtherSlots() {
        val items = listOf("a", "b", "c", "d").map { item(1, id = it) }
        assertEquals(
            listOf("a", "d", "c", "b"),
            items.inDragOrder(listOf("d", "b")).map { it.id }
        )
        assertEquals(
            listOf("d", "c", "b", "a"),
            items.inDragOrder(listOf("d", "c", "b", "a")).map { it.id }
        )
        assertEquals(items, items.inDragOrder(null))
    }
    @Test fun statChipsOnlyWhenHeaderCollapsed() {
        // Expanded header shows the streak card; chips would duplicate it.
        assertTrue(showProgressStatChips(headerCollapsed = true))
        assertFalse(showProgressStatChips(headerCollapsed = false))
    }

    @Test fun filterDropdownListsQuickFiltersThenStatuses() {
        val choices = progressFilterChoices()
        assertEquals(
            listOf(
                ProgressQuickFilter.All,
                ProgressQuickFilter.NewEpisode,
                ProgressQuickFilter.AlmostDone,
                ProgressQuickFilter.NotStarted
            ),
            choices.take(4).map { it.quick }
        )
        assertTrue(choices.take(4).all { it.status == LibraryFilter.All })
        // Status filters follow, without a second All entry.
        assertEquals(
            LibraryFilter.entries.filter { it != LibraryFilter.All },
            choices.drop(4).map { it.status }
        )
        assertTrue(choices.drop(4).all { it.quick == ProgressQuickFilter.All })
        assertEquals(choices.size, choices.distinct().size)
    }

    @Test fun filterChoiceForCurrentState() {
        assertEquals(
            ProgressQuickFilter.NewEpisode,
            progressFilterChoiceFor(LibraryFilter.All, ProgressQuickFilter.NewEpisode)?.quick
        )
        assertEquals(
            LibraryFilter.Watching,
            progressFilterChoiceFor(LibraryFilter.Watching, ProgressQuickFilter.All)?.status
        )
        // Legacy combined state has no single dropdown entry.
        assertNull(
            progressFilterChoiceFor(LibraryFilter.Watching, ProgressQuickFilter.NewEpisode)
        )
    }
}
