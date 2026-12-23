package com.seriee.app.ui

import com.seriee.app.data.EpisodeFolderMatcher
import com.seriee.app.data.HealthIssueKind
import com.seriee.app.data.InsightsCalculator
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.ScreenshotTitles
import com.seriee.app.data.Season
import com.seriee.app.data.TransferRateTracker
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.analyzeLibraryHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hunt8 package F regression tests (fictional titles only). */
class Hunt8PackageFTest {

    private fun hit(
        source: String,
        title: String,
        year: String,
        altTitles: List<String> = emptyList(),
    ) = MetadataResult(
        source = source,
        sourceId = source,
        title = title,
        posterUrl = "https://cdn.example/p.jpg",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = listOf(12),
        streamCandidates = emptyList(),
        year = year,
        type = MediaType.Series,
        altTitles = altTitles,
    )

    @Test
    fun ocrUnknownYearAltTitleDoesNotCorroborate() {
        // Same matched alt title, one year unknown: no corroboration,
        // so the equal-score rival blocks auto-add (C4).
        val hits = listOf(
            hit("AniList", "Harbor Lights", "2024", listOf("Moonlit Harbor")),
            hit("TMDB", "Harbor Nights", "", listOf("Moonlit Harbor")),
        )
        assertNull(ScreenshotTitles.confidentMatch("Moonlit Harbor", hits))
        // Exact main titles with one unknown year still corroborate.
        val exact = listOf(
            hit("AniList", "Moonlit Harbor", "2024"),
            hit("TMDB", "Moonlit Harbor", ""),
        )
        assertEquals(
            "AniList",
            ScreenshotTitles.confidentMatch("Moonlit Harbor", exact)?.source,
        )
        // Exact main titles with differing known years (remake) block.
        val remake = listOf(
            hit("AniList", "Moonlit Harbor", "2024"),
            hit("TMDB", "Moonlit Harbor", "1998"),
        )
        assertNull(ScreenshotTitles.confidentMatch("Moonlit Harbor", remake))
    }

    @Test
    fun singleSeasonLinkedCopyIsDuplicate() {
        fun item(id: String, linked: Int?) = MediaItem(
            id = id, title = "Glass Garden", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "https://cdn.example/p.jpg",
            currentEp = 3, totalEp = 12,
            seasons = listOf(Season(1, currentEp = 3, totalEp = 12)),
            rating = 4, linkedSeason = linked,
        )
        val issues = analyzeLibraryHealth(listOf(item("a", null), item("b", 1)))
        assertTrue(issues.any { it.kind == HealthIssueKind.DuplicateTitle })
    }

    @Test
    fun sharePosterDecodeBoundedByPixels() {
        val sample = sharePosterSampleSize(5398, 5398)
        assertTrue(5398 / sample <= 1350)
        assertEquals(1, sharePosterSampleSize(1080, 1350))
        assertEquals(2, sharePosterSampleSize(2160, 2700))
    }

    @Test
    fun scanSaverIsVersionedAndExactLength() {
        val result = EpisodeFolderMatcher.Result(
            proposals = listOf(
                EpisodeFolderMatcher.Proposal(
                    itemId = "a", itemTitle = "Glass Garden", season = 1,
                    episode = 2,
                    file = EpisodeFolderMatcher.ScannedEpisodeFile(
                        uri = "content://x/2", displayName = "ep2.mkv",
                        relativePath = "Glass Garden/ep2.mkv",
                    ),
                    score = 0.9,
                    state = EpisodeFolderMatcher.ProposalState.New,
                    existingUri = null,
                )
            ),
            unmatched = emptyList(),
        )
        val encoded = encodeEpisodeScanResult(result)
        assertEquals(result, decodeEpisodeScanResult(encoded))
        // Old unversioned format and truncated data are discarded.
        assertNull(decodeEpisodeScanResult(encoded.drop(1)))
        assertNull(decodeEpisodeScanResult(encoded.dropLast(1)))
        assertNull(decodeEpisodeScanResult(listOf("v2", "999", "0")))
    }

    @Test
    fun ratingRangeClamps() {
        assertEquals(0f..5f, clampedRatingRange(-2f, 9f))
        assertEquals(4f..4f, clampedRatingRange(4f, 2f))
    }

    @Test
    fun processBytesFormatsGbAndClampsNegative() {
        assertEquals("0 B", formatProcessBytes(-5))
        assertEquals("1.50 GB", formatProcessBytes(1610612736L))
        assertEquals("512 KB", formatProcessBytes(512 * 1024L))
    }

    @Test
    fun transferRateRecoversFromStallAndClockJump() {
        val tracker = TransferRateTracker()
        tracker.sample(0, 100_000, 0)
        val fast = tracker.sample(50_000, 100_000, 1_000)
        assertTrue((fast.bytesPerSecond ?: 0.0) > 0.0)
        // Long stall: recent window rate drops instead of staying
        // at the since-first average.
        val stalled = tracker.sample(51_000, 100_000, 20_000)
        assertTrue(
            (stalled.bytesPerSecond ?: Double.MAX_VALUE) <
                (fast.bytesPerSecond ?: 0.0)
        )
        // Backwards clock resets instead of suppressing forever.
        tracker.sample(52_000, 100_000, 5_000)
        val recovered = tracker.sample(62_000, 100_000, 6_000)
        assertTrue((recovered.bytesPerSecond ?: 0.0) > 0.0)
    }

    @Test
    fun insightsDailyCountsSeriesOnly() {
        val now = java.time.LocalDateTime.of(2026, 12, 22, 12, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val history = listOf(
            WatchEvent("a", "Glass Garden", MediaType.Series, 1, 2, 2, now),
            WatchEvent("b", "Paper Moon", MediaType.Movie, 1, 1, 3, now),
        )
        val insights = InsightsCalculator.calculate(emptyList(), history, now = now)
        assertEquals(2, insights.dailyCounts.values.sum())
    }

    @Test
    fun greetingDotsAndNewToday() {
        assertEquals(ProgressGreeting.Night, progressGreetingForHour(23))
        assertEquals(ProgressGreeting.Night, progressGreetingForHour(2))
        assertEquals(ProgressGreeting.Morning, progressGreetingForHour(4))
        assertEquals(ProgressGreeting.Evening, progressGreetingForHour(19))

        assertEquals(1, episodeDotsState(100, 1).filled)
        val almost = episodeDotsState(100, 99)
        assertTrue(almost.filled < almost.displayTotal)
        assertEquals(-1, episodeDotsState(12, 12).current)

        val noon = java.time.LocalDateTime.of(2026, 12, 22, 12, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun item(id: String, status: WatchStatus, current: Int) = MediaItem(
            id = id, title = "Glass Garden $id", type = MediaType.Series,
            status = status, poster = "", currentEp = current, totalEp = 12,
            seasons = listOf(Season(1, currentEp = current, totalEp = 12)),
            lastAiredAt = noon,
        )
        val items = listOf(
            item("a", WatchStatus.Watching, 3),
            item("b", WatchStatus.Completed, 12),
            item("c", WatchStatus.Watching, 12),
        )
        assertEquals(1, newTodayCount(items, noon))
    }
}
