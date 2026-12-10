package com.seriee.app

import com.seriee.app.data.StreakRules
import com.seriee.app.data.StreakState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StreakRulesTest {

    private val today = LocalDate.of(2026, 1, 10)

    private fun empty() = StreakState(streakDays = 0, bestStreak = 0, lastWatchDay = "", watchDays = emptySet())

    @Test
    fun firstWatch_startsStreak() {
        val next = StreakRules.advance(empty(), today)

        assertEquals(1, next.streakDays)
        assertEquals(1, next.bestStreak)
        assertEquals(today.toString(), next.lastWatchDay)
        assertEquals(setOf(today.toString()), next.watchDays)
    }

    @Test
    fun sameDay_doesNotIncreaseStreak() {
        val state = empty().copy(
            streakDays = 4,
            bestStreak = 6,
            lastWatchDay = today.toString(),
            watchDays = setOf(today.toString()),
        )

        val next = StreakRules.advance(state, today)

        assertEquals(4, next.streakDays)
        assertEquals(6, next.bestStreak)
    }

    @Test
    fun consecutiveDay_increasesAndTracksBest() {
        val state = empty().copy(
            streakDays = 4,
            bestStreak = 4,
            lastWatchDay = today.minusDays(1).toString(),
            watchDays = setOf(today.minusDays(1).toString()),
        )

        val next = StreakRules.advance(state, today)

        assertEquals(5, next.streakDays)
        assertEquals(5, next.bestStreak)
        assertEquals(setOf(today.minusDays(1).toString(), today.toString()), next.watchDays)
    }

    @Test
    fun gap_resetsStreakButKeepsBest() {
        val state = empty().copy(
            streakDays = 7,
            bestStreak = 9,
            lastWatchDay = today.minusDays(3).toString(),
            watchDays = setOf(today.minusDays(3).toString()),
        )

        val next = StreakRules.advance(state, today)

        assertEquals(1, next.streakDays)
        assertEquals(9, next.bestStreak)
    }

    @Test
    fun watchDays_areTrimmedToTheLastSevenDays() {
        val old = today.minusDays(10).toString()
        val recent = today.minusDays(2).toString()
        val state = empty().copy(
            streakDays = 2,
            bestStreak = 2,
            lastWatchDay = recent,
            watchDays = setOf(old, recent),
        )

        val next = StreakRules.advance(state, today)

        assertTrue(recent in next.watchDays)
        assertTrue(today.toString() in next.watchDays)
        assertTrue(old !in next.watchDays)
    }

    @Test
    fun corruptLastWatchDay_isTreatedAsFirstWatch() {
        val state = empty().copy(streakDays = 12, bestStreak = 12, lastWatchDay = "not-a-date")

        val next = StreakRules.advance(state, today)

        assertEquals(1, next.streakDays)
        assertEquals(12, next.bestStreak)
    }

    @Test
    fun futureLastWatchDay_keepsCurrentStreak() {
        val state = empty().copy(
            streakDays = 12,
            bestStreak = 12,
            lastWatchDay = today.plusDays(1).toString(),
        )

        val next = StreakRules.advance(state, today)

        assertEquals(12, next.streakDays)
        assertEquals(12, next.bestStreak)
        // The last-watch day must not move backwards to today, or returning
        // to the future local day would earn it a second time.
        assertEquals(today.plusDays(1).toString(), next.lastWatchDay)
    }

    @Test
    fun dateLineTravelBackAndForward_doesNotDoubleEarn() {
        // Watched on Jan 10 in a UTC+ zone (streak 5), then the local date
        // is Jan 9 after travelling back across the date line.
        var state = empty().copy(
            streakDays = 5,
            bestStreak = 5,
            lastWatchDay = today.toString(),
            watchDays = setOf(today.toString()),
        )
        state = StreakRules.advance(state, today.minusDays(1))
        assertEquals(5, state.streakDays)
        assertEquals(today.toString(), state.lastWatchDay)

        // Forward again: Jan 10 was already counted, no second +1.
        state = StreakRules.advance(state, today)
        assertEquals(5, state.streakDays)

        // The next genuinely new day still advances the streak.
        state = StreakRules.advance(state, today.plusDays(1))
        assertEquals(6, state.streakDays)
        assertEquals(today.plusDays(1).toString(), state.lastWatchDay)
    }

    @Test
    fun sameDay_zeroStreakFloorsAtOne() {
        // Restored backup with days=0 but a watch day of today: activity
        // today is a one-day streak, not zero all day.
        val state = empty().copy(lastWatchDay = today.toString())

        val next = StreakRules.advance(state, today)

        assertEquals(1, next.streakDays)
        assertEquals(1, next.bestStreak)
    }

    @Test
    fun advance_dropsWatchDaysAfterTheAnchorDay() {
        val state = empty().copy(
            streakDays = 3,
            bestStreak = 3,
            lastWatchDay = today.toString(),
            watchDays = setOf(
                today.minusDays(1).toString(),
                today.toString(),
                today.plusDays(30).toString(),
                "not-a-date",
            ),
        )

        val next = StreakRules.advance(state, today)

        assertEquals(setOf(today.minusDays(1).toString(), today.toString()), next.watchDays)
    }

    @Test
    fun sanitize_clampsCountsAndFutureDays() {
        val dirty = StreakState(
            streakDays = -4,
            bestStreak = Int.MAX_VALUE,
            lastWatchDay = today.plusDays(365).toString(),
            watchDays = setOf(
                today.minusDays(30).toString(),
                today.minusDays(1).toString(),
                today.plusDays(1).toString(),
                today.plusDays(365).toString(),
                "2026-13-45",
                "garbage",
            ),
        )

        val clean = StreakRules.sanitize(dirty, today)

        assertEquals(0, clean.streakDays)
        assertEquals(StreakRules.MAX_STREAK_DAYS, clean.bestStreak)
        assertEquals(today.toString(), clean.lastWatchDay)
        assertEquals(
            setOf(today.minusDays(1).toString(), today.plusDays(1).toString()),
            clean.watchDays,
        )
    }

    @Test
    fun sanitize_bestIsAtLeastCurrentAndOldLastDayIsKept() {
        val dirty = StreakState(
            streakDays = 9,
            bestStreak = 3,
            lastWatchDay = today.minusDays(90).toString(),
            watchDays = emptySet(),
        )

        val clean = StreakRules.sanitize(dirty, today)

        assertEquals(9, clean.streakDays)
        assertEquals(9, clean.bestStreak)
        assertEquals(today.minusDays(90).toString(), clean.lastWatchDay)
    }

    @Test
    fun sanitize_unparseableLastDayIsCleared() {
        val clean = StreakRules.sanitize(
            StreakState(4, 4, "yesterday-ish", emptySet()), today
        )

        assertEquals("", clean.lastWatchDay)
        assertEquals(4, clean.streakDays)
    }
}
