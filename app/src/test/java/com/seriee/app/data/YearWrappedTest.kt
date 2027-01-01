package com.seriee.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YearWrappedTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    private fun at(iso: String): Long = Instant.parse(iso).toEpochMilli()

    private fun item(
        id: String,
        type: MediaType = MediaType.Series,
        status: WatchStatus = WatchStatus.Watching,
        rating: Int = 0,
        tags: List<String> = emptyList(),
        episodeDurationMin: Int = 0
    ) = MediaItem(
        id = id,
        title = "Title $id",
        type = type,
        status = status,
        poster = "",
        rating = rating,
        tags = tags,
        episodeDurationMin = episodeDurationMin,
        updatedAt = at("2026-01-01T00:00:00Z")
    )

    private fun event(
        itemId: String,
        type: MediaType = MediaType.Series,
        count: Int = 1,
        watchedAt: Long,
        title: String = "Snapshot $itemId"
    ) = WatchEvent(itemId, title, type, 1, 1, count, watchedAt)

    @Test
    fun emptyYearIsSafe() {
        // `now` pinned inside 2026: the truncation flag depends on the
        // current year, so the wall clock would flip this expectation
        // every January 1st.
        val result = YearWrappedCalculator.calculate(
            emptyList(), emptyList(), 2026, zone, now = at("2026-06-01T10:00:00Z")
        )
        assertTrue(result.isEmpty)
        assertEquals(0, result.episodes)
        assertEquals(0, result.busiestMonth)
        assertNull(result.busiestDay)
        assertTrue(result.topTitles.isEmpty())
        assertFalse(result.historyMayBeTruncated)
    }

    @Test
    fun emptyPastYearHistoryMayBeTruncated() {
        // Retention trimming keeps ~365 days, so an empty past year cannot
        // be distinguished from a trimmed-away one: it must be flagged.
        val result = YearWrappedCalculator.calculate(
            emptyList(), emptyList(), 2025, zone, now = at("2026-06-01T10:00:00Z")
        )
        assertTrue(result.historyMayBeTruncated)
    }

    @Test
    fun availableYearsIncludesCurrentAndHistoryYears() {
        val history = listOf(
            event("a", watchedAt = at("2025-06-01T10:00:00Z")),
            event("a", watchedAt = at("2024-06-01T10:00:00Z")),
            event("a", watchedAt = at("2025-07-01T10:00:00Z"))
        )
        val years = YearWrappedCalculator.availableYears(
            history, now = at("2026-01-15T10:00:00Z"), zone = zone
        )
        assertEquals(listOf(2026, 2025, 2024), years)
    }

    @Test
    fun aggregatesOnlySelectedYearInLocalZone() {
        val items = listOf(
            item("a", rating = 5, tags = listOf("Drama", "drama"), episodeDurationMin = 30),
            item("b", type = MediaType.Movie, status = WatchStatus.Completed, rating = 3)
        )
        val history = listOf(
            // 2025 in UTC, still 2025 in Jakarta (UTC+7) too.
            event("a", count = 3, watchedAt = at("2025-12-31T10:00:00Z")),
            // 2026-01-01 in Jakarta, 2025-12-31 in UTC.
            event("a", count = 2, watchedAt = at("2025-12-31T18:00:00Z")),
            event("b", type = MediaType.Movie, watchedAt = at("2026-02-01T10:00:00Z"))
        )
        val jakarta = ZoneId.of("Asia/Jakarta")
        val wrapped2026 = YearWrappedCalculator.calculate(items, history, 2026, jakarta)
        assertEquals(2, wrapped2026.episodes)
        assertEquals(1, wrapped2026.movies)
        // 2 episodes x 30 min + 1 movie x 90 min fallback.
        assertEquals(150, wrapped2026.estimatedMinutes)
        assertEquals(1, wrapped2026.completedTitles)
        assertEquals(4f, wrapped2026.averageRating)
        assertEquals(2, wrapped2026.ratedTitles)

        val wrapped2025 = YearWrappedCalculator.calculate(items, history, 2025, jakarta)
        assertEquals(3, wrapped2025.episodes)
        assertEquals(0, wrapped2025.movies)
    }

    @Test
    fun streakBusiestMonthAndDay() {
        val items = listOf(item("a"))
        val history = listOf(
            event("a", count = 2, watchedAt = at("2026-03-01T10:00:00Z")),
            event("a", count = 1, watchedAt = at("2026-03-02T10:00:00Z")),
            event("a", count = 5, watchedAt = at("2026-03-03T10:00:00Z")),
            event("a", count = 1, watchedAt = at("2026-03-05T10:00:00Z")),
            event("a", count = 4, watchedAt = at("2026-04-01T10:00:00Z"))
        )
        val wrapped = YearWrappedCalculator.calculate(items, history, 2026, zone)
        assertEquals(13, wrapped.episodes)
        assertEquals(5, wrapped.activeDays)
        assertEquals(3, wrapped.longestStreakDays)
        assertEquals(3, wrapped.busiestMonth)
        assertEquals(9, wrapped.busiestMonthWatches)
        assertEquals(LocalDate.of(2026, 3, 3), wrapped.busiestDay)
        assertEquals(5, wrapped.busiestDayWatches)
    }

    @Test
    fun topTitlesAndGenresRankByWatchesWithDeletedFallback() {
        val items = listOf(
            item("a", tags = listOf("Action", "Drama")),
            item("b", tags = listOf("action"))
        )
        val history = listOf(
            event("a", count = 4, watchedAt = at("2026-05-01T10:00:00Z")),
            event("b", count = 6, watchedAt = at("2026-05-02T10:00:00Z")),
            // Deleted title: only the snapshot title remains.
            event("gone", count = 10, watchedAt = at("2026-05-03T10:00:00Z"), title = "Old Show")
        )
        val wrapped = YearWrappedCalculator.calculate(items, history, 2026, zone)
        assertEquals(
            listOf("Old Show" to 10, "Title b" to 6, "Title a" to 4),
            wrapped.topTitles.map { it.label to it.watches }
        )
        // Action: 4 (a) + 6 (b) = 10, first-seen casing kept; Drama: 4.
        assertEquals(
            listOf("Action" to 10, "Drama" to 4),
            wrapped.topGenres.map { it.label to it.watches }
        )
    }

    @Test
    fun deletedTitleUsesNewestSnapshotName() {
        // History is newest-first, so a plain overwrite loop ends on the
        // OLDEST snapshot. The recap should show the latest known name.
        val history = listOf(
            event("gone", watchedAt = at("2026-06-01T10:00:00Z"), title = "New Name"),
            event("gone", watchedAt = at("2026-01-01T10:00:00Z"), title = "Old Name"),
        )
        val wrapped = YearWrappedCalculator.calculate(emptyList(), history, 2026, zone)
        assertEquals("New Name", wrapped.topTitles.single().label)
    }

    @Test
    fun truncatedFlagWhenHistoryCapSaturated() {
        val history = (1..WatchHistoryRules.MAX_EVENTS).map { i ->
            event("a", watchedAt = at("2026-06-01T10:00:00Z") + i)
        }
        val wrapped = YearWrappedCalculator.calculate(listOf(item("a")), history, 2026, zone)
        assertTrue(wrapped.historyMayBeTruncated)
    }
}
