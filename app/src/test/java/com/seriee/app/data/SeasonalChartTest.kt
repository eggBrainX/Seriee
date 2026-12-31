package com.seriee.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

/** Seasonal chart season math and ordering (issue #425). */
class SeasonalChartTest {

    @Test
    fun `current season follows AniList boundaries`() {
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 2027),
            SeasonalSelection.current(LocalDate.of(2026, 12, 13))
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 2026),
            SeasonalSelection.current(LocalDate.of(2026, 1, 15))
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.SPRING, 2026),
            SeasonalSelection.current(LocalDate.of(2026, 4, 1))
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.SUMMER, 2026),
            SeasonalSelection.current(LocalDate.of(2026, 7, 1))
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.FALL, 2026),
            SeasonalSelection.current(LocalDate.of(2026, 10, 1))
        )
    }

    @Test
    fun `current season follows AniList boundaries before 2017`() {
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 2016),
            SeasonalSelection.current(LocalDate.of(2016, 1, 15))
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.SPRING, 2016),
            SeasonalSelection.current(LocalDate.of(2016, 4, 1))
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.SUMMER, 2015),
            SeasonalSelection.current(LocalDate.of(2015, 7, 1))
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.FALL, 2014),
            SeasonalSelection.current(LocalDate.of(2014, 10, 1))
        )
        // December still belongs to the next season year, even below the
        // picker's lower bound: a 2016 date maps to WINTER 2017.
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 2017),
            SeasonalSelection.current(LocalDate.of(2016, 12, 13))
        )
    }

    @Test
    fun `shifting crosses year boundaries both ways`() {
        val fall = SeasonalSelection(AnimeSeason.FALL, 2026)
        assertEquals(SeasonalSelection(AnimeSeason.WINTER, 2027), fall.shifted(1))
        assertEquals(SeasonalSelection(AnimeSeason.SUMMER, 2026), fall.shifted(-1))
        assertEquals(fall, fall.shifted(4).shifted(-4))
        assertEquals(
            SeasonalSelection(AnimeSeason.FALL, 2025),
            SeasonalSelection(AnimeSeason.WINTER, 2026).shifted(-1)
        )
    }

    @Test
    fun `shifting before 2017 crosses year boundaries both ways`() {
        val winter2016 = SeasonalSelection(AnimeSeason.WINTER, 2016)
        assertEquals(SeasonalSelection(AnimeSeason.FALL, 2015), winter2016.shifted(-1))
        assertEquals(SeasonalSelection(AnimeSeason.SUMMER, 2015), winter2016.shifted(-2))
        assertEquals(SeasonalSelection(AnimeSeason.SPRING, 2015), winter2016.shifted(-3))
        assertEquals(SeasonalSelection(AnimeSeason.WINTER, 2015), winter2016.shifted(-4))
        assertEquals(winter2016, winter2016.shifted(-4).shifted(4))
        assertEquals(winter2016, SeasonalSelection(AnimeSeason.FALL, 2015).shifted(1))
        assertEquals(winter2016, SeasonalSelection(AnimeSeason.SPRING, 2016).shifted(-1))
        // Shifting has no lower-bound clamp: a pre-2017 cell shifts
        // freely, and crossing back above the bound lands on 2017.
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 2017),
            SeasonalSelection(AnimeSeason.FALL, 2016).shifted(1)
        )
    }

    @Test
    fun `active filters list only non-defaults in sort type tag order`() {
        assertEquals(
            emptyList<ActiveChartFilter>(),
            activeChartFilters(SeasonalSort.POPULARITY, ChartTypeFilter.ALL, null)
        )
        assertEquals(
            listOf(
                ActiveChartFilter(ChartFilterKind.SORT, "SCORE"),
                ActiveChartFilter(ChartFilterKind.TYPE, "MOVIE"),
                ActiveChartFilter(ChartFilterKind.TAG, "Action"),
            ),
            activeChartFilters(SeasonalSort.SCORE, ChartTypeFilter.MOVIE, "Action")
        )
        assertEquals(
            listOf(ActiveChartFilter(ChartFilterKind.TAG, "Drama")),
            activeChartFilters(SeasonalSort.POPULARITY, ChartTypeFilter.ALL, "Drama")
        )
    }

    @Test
    fun `card badge follows the fixed precedence`() {
        val today = LocalDate.of(2026, 12, 18) // WINTER 2027
        val plain = result("a", popularity = 5)
        // 1. TOP beats everything.
        assertEquals("TOP", chartBadge(plain.copy(nextAirAt = 1L, format = "OVA"), isTopPopularity = true, today = today))
        // 2. HOT when the next episode is imminent (within a week).
        val tomorrow = today.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("HOT", chartBadge(plain.copy(nextAirAt = tomorrow, format = "OVA"), isTopPopularity = false, today = today, now = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()))
        // Past or far-future nextAirAt is not HOT (#516).
        assertEquals("OVA", chartBadge(plain.copy(nextAirAt = 1L, format = "OVA"), isTopPopularity = false, today = today))
        val farFuture = today.plusDays(60).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("OVA", chartBadge(plain.copy(nextAirAt = farFuture, format = "OVA"), isTopPopularity = false, today = today))
        // NEW is relative to the viewed season (#516): a FALL 2015
        // debut is NEW when browsing FALL 2015, not only this season.
        val fall2015 = plain.copy(
            releaseAt = LocalDate.of(2015, 10, 4).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            format = "OVA"
        )
        assertEquals(
            "NEW",
            chartBadge(
                fall2015, isTopPopularity = false, today = today,
                viewedSelection = SeasonalSelection(AnimeSeason.FALL, 2015)
            )
        )
        // 3. NEW when released this season.
        val thisSeason = plain.copy(releaseAt = LocalDate.of(2026, 12, 20).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), format = "OVA")
        assertEquals("NEW", chartBadge(thisSeason, isTopPopularity = false, today = today))
        val oldSeason = plain.copy(releaseAt = LocalDate.of(2015, 10, 4).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
        // 4. S{n} for continuations.
        assertEquals("S3", chartBadge(oldSeason.copy(seasonNumbers = listOf(3)), isTopPopularity = false, today = today))
        // 5. Format fallback.
        assertEquals("TV", chartBadge(plain.copy(format = "TV_SHORT"), isTopPopularity = false, today = today))
        assertEquals("MOV", chartBadge(plain.copy(format = "MOVIE"), isTopPopularity = false, today = today))
        assertEquals("OVA", chartBadge(plain.copy(format = "OVA"), isTopPopularity = false, today = today))
        assertEquals("ONA", chartBadge(plain.copy(format = "ONA"), isTopPopularity = false, today = today))
        assertEquals("SP", chartBadge(plain.copy(format = "SPECIAL"), isTopPopularity = false, today = today))
        assertEquals(null, chartBadge(plain.copy(format = "MUSIC"), isTopPopularity = false, today = today))
        assertEquals(null, chartBadge(oldSeason, isTopPopularity = false, today = today))
    }

    @Test
    fun `score pill formats out of ten only when rated`() {
        assertEquals(null, chartScoreLabel(0))
        assertEquals("★ 8.4", chartScoreLabel(84))
        assertEquals("★ 10.0", chartScoreLabel(100))
        assertEquals("★ 0.7", chartScoreLabel(7))
    }

    @Test
    fun `grid columns accept only two or three`() {
        assertEquals(2, chartGridColumns(2))
        assertEquals(3, chartGridColumns(3))
        assertEquals(3, chartGridColumns(0))
        assertEquals(3, chartGridColumns(1))
        assertEquals(3, chartGridColumns(4))
    }

    @Test
    fun `pill stepping wraps years in both directions`() {
        // The pill's chevrons step seasons through shifted(); these pin the
        // exact cells a user sees at the wrap points.
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 2026),
            SeasonalSelection(AnimeSeason.WINTER, 2027).shifted(-4)
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 1970),
            SeasonalSelection(AnimeSeason.FALL, 1969).shifted(1)
        )
    }

    @Test
    fun `floor is 1970 and pure shifting still crosses it`() {
        assertEquals(1970, SeasonalSelection.MIN_CHART_YEAR)
        assertEquals(
            SeasonalSelection(AnimeSeason.FALL, 1969),
            SeasonalSelection(AnimeSeason.WINTER, 1970).shifted(-1)
        )
        assertEquals(
            SeasonalSelection(AnimeSeason.WINTER, 1971),
            SeasonalSelection(AnimeSeason.FALL, 1970).shifted(1)
        )
    }

    @Test
    fun `sparse old season still sorts under every mode`() {
        val only = listOf(result("old", popularity = 7, score = 61, releaseAt = 10L))
        SeasonalSort.entries.forEach { sort ->
            assertEquals(listOf("old"), sort.sorted(only).map { it.sourceId })
        }
    }

    @Test
    fun `type filter separates series and movies`() {
        val series = result("s")
        val movie = result("m").copy(type = MediaType.Movie)
        assertEquals(listOf("s"), filterChartResults(listOf(movie, series), ChartTypeFilter.SERIES, null).map { it.sourceId })
        assertEquals(listOf("m"), filterChartResults(listOf(series, movie), ChartTypeFilter.MOVIE, null).map { it.sourceId })
    }

    @Test
    fun `type and tag filters pass through and intersect`() {
        val items = listOf(
            result("a").copy(tags = listOf("Action")),
            result("b").copy(tags = listOf("Drama")),
            result("c").copy(type = MediaType.Movie, tags = listOf("action")),
        )
        assertEquals(items, filterChartResults(items, ChartTypeFilter.ALL, null))
        assertEquals(
            listOf("a", "c"),
            filterChartResults(items, ChartTypeFilter.ALL, "ACTION").map { it.sourceId }
        )
        assertEquals(
            listOf("c"),
            filterChartResults(items, ChartTypeFilter.MOVIE, "Action").map { it.sourceId }
        )
    }

    @Test
    fun `tag options include community tags and filter matches them`() {
        val items = listOf(
            result("a").copy(tags = listOf("Action"), communityTags = listOf("Isekai")),
            result("b").copy(tags = listOf("Drama")),
        )
        assertEquals(listOf("Action", "Drama", "Isekai"), chartTagOptions(items))
        assertEquals(
            listOf("a"),
            filterChartResults(items, ChartTypeFilter.ALL, "isekai").map { it.sourceId }
        )
    }

    @Test
    fun `tag options are distinct sorted and non-blank`() {
        val items = listOf(
            result("a").copy(tags = listOf("Drama", "", "Action")),
            result("b").copy(tags = listOf("Action", "Drama")),
        )
        assertEquals(listOf("Action", "Drama"), chartTagOptions(items))
    }

    @Test
    fun `empty results stay empty under every filter`() {
        ChartTypeFilter.entries.forEach { type ->
            assertEquals(emptyList<MetadataResult>(), filterChartResults(emptyList(), type, "Action"))
            assertEquals(emptyList<String>(), chartTagOptions(emptyList()))
        }
    }

    @Test
    fun `chart years span the floor and one year past the current season`() {
        val years = chartYears(2027)
        assertEquals(2028, years.first())
        assertEquals(1970, years.last())
        assertEquals(59, years.size)
        assertEquals(false, 1969 in years)
        assertEquals(false, 2029 in years)
    }

    @Test
    fun `chart years are strictly descending without gaps`() {
        val years = chartYears(2027)
        assertEquals(years, years.sortedByDescending { it })
        years.zipWithNext().forEach { (a, b) -> assertEquals(a - 1, b) }
    }

    @Test
    fun `tag options stay stable while the grid is filtered`() {
        val all = listOf(
            result("a", popularity = 10).copy(tags = listOf("Action")),
            result("b", popularity = 9).copy(type = MediaType.Movie, tags = listOf("Drama")),
        )
        val (grid, options) = chartView(all, SeasonalSort.POPULARITY, ChartTypeFilter.MOVIE, "Drama")
        assertEquals(listOf("b"), grid.map { it.sourceId })
        assertEquals(listOf("Action", "Drama"), options)
    }

    @Test
    fun `tag filter matches trimmed stored tags`() {
        val padded = result("a").copy(tags = listOf("  Action  "))
        assertEquals(
            listOf("a"),
            filterChartResults(listOf(padded), ChartTypeFilter.ALL, "Action").map { it.sourceId }
        )
    }

    private fun result(
        id: String,
        popularity: Int = 0,
        score: Int = 0,
        nextAirAt: Long? = null,
        releaseAt: Long? = null,
    ) = MetadataResult(
        source = "AniList",
        sourceId = id,
        title = "Title $id",
        posterUrl = "",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = emptyList(),
        streamCandidates = emptyList(),
        popularity = popularity,
        averageScore = score,
        nextAirAt = nextAirAt,
        releaseAt = releaseAt,
    )

    @Test
    fun `popularity sort is descending`() {
        val sorted = SeasonalSort.POPULARITY.sorted(
            listOf(result("a", popularity = 10), result("b", popularity = 99), result("c"))
        )
        assertEquals(listOf("b", "a", "c"), sorted.map { it.sourceId })
    }

    @Test
    fun `score sort sinks unrated and breaks ties by popularity`() {
        val sorted = SeasonalSort.SCORE.sorted(
            listOf(
                result("a", popularity = 500, score = 0),
                result("b", popularity = 10, score = 85),
                result("c", popularity = 50, score = 85),
                result("d", popularity = 1, score = 92),
            )
        )
        assertEquals(listOf("d", "c", "b", "a"), sorted.map { it.sourceId })
    }

    @Test
    fun `airing sort is soonest first with unknown times last`() {
        val now = 1_000_000L
        val sorted = SeasonalSort.AIRING.sorted(
            listOf(
                result("a", popularity = 999),
                result("b", nextAirAt = now + 2_000L),
                result("c", releaseAt = now + 1_000L),
                result("d", nextAirAt = now + 500L),
            ),
            nowMillis = now
        )
        assertEquals(listOf("d", "c", "b", "a"), sorted.map { it.sourceId })
    }

    @Test
    fun `airing sort sinks past releases below future episodes`() {
        // #516: releaseAt fallback used to float finished titles first.
        val now = 1_000_000L
        val sorted = SeasonalSort.AIRING.sorted(
            listOf(
                result("old", popularity = 999, releaseAt = now - 500_000L),
                result("soon", popularity = 1, nextAirAt = now + 60_000L),
                result("past-next", popularity = 500, nextAirAt = now - 1_000L),
            ),
            nowMillis = now
        )
        assertEquals(listOf("soon", "old", "past-next"), sorted.map { it.sourceId })
    }

    @Test
    fun `series filter is TV only and excludes OVA ONA SPECIAL MUSIC`() {
        val tv = result("tv").copy(format = "TV")
        val tvShort = result("tvs").copy(format = "TV_SHORT")
        val ova = result("ova").copy(format = "OVA")
        val ona = result("ona").copy(format = "ONA")
        val special = result("sp").copy(format = "SPECIAL")
        val music = result("mu").copy(format = "MUSIC")
        val movie = result("mv").copy(format = "MOVIE", type = MediaType.Movie)
        val unknown = result("un") // format null: mapped-type fallback
        val all = listOf(tv, ova, movie, tvShort, ona, special, music, unknown)
        assertEquals(
            listOf("tv", "tvs", "un"),
            filterChartResults(all, ChartTypeFilter.SERIES, null).map { it.sourceId }
        )
        assertEquals(
            listOf("mv"),
            filterChartResults(all, ChartTypeFilter.MOVIE, null).map { it.sourceId }
        )
        assertEquals(all, filterChartResults(all, ChartTypeFilter.ALL, null))
    }

    @Test
    fun `merge chart pages dedupes overlap and keeps order`() {
        val page1 = listOf(result("a"), result("b"))
        val page2 = listOf(result("b"), result("c"), result("").copy(title = "blank"))
        assertEquals(
            listOf("a", "b", "c", ""),
            mergeChartPages(listOf(page1, page2)).map { it.sourceId }
        )
        assertEquals(emptyList<MetadataResult>(), mergeChartPages(emptyList()))
    }

    @Test
    fun `chart pages publish progressively with honest counts`() = runBlocking {
        val pages = mapOf(
            1 to Triple(listOf(result("a"), result("b")), true, 5),
            2 to Triple(listOf(result("b"), result("c")), true, 5),
            3 to Triple(listOf(result("d"), result("e")), false, 5),
        )
        val seen = mutableListOf<Pair<List<String>, SeasonalChartProgress>>()
        val outcome = collectSeasonalChartPages(maxPages = 6, perPage = 2, fetchPage = { pages.getValue(it) }) { partial, progress ->
            seen += partial.map { it.sourceId } to progress
        }
        assertTrue(outcome.complete)
        assertEquals(5, outcome.totalCount)
        assertEquals(listOf("a", "b", "c", "d", "e"), outcome.results.map { it.sourceId })
        // Page 1 is publishable immediately; counts are the deduped
        // partial size against AniList's total, hasMore until the end.
        assertEquals(listOf("a", "b"), seen[0].first)
        assertEquals(SeasonalChartProgress(loadedCount = 2, totalCount = 5, page = 1, hasMore = true), seen[0].second)
        assertEquals(SeasonalChartProgress(loadedCount = 3, totalCount = 5, page = 2, hasMore = true), seen[1].second)
        assertEquals(SeasonalChartProgress(loadedCount = 5, totalCount = 5, page = 3, hasMore = false), seen[2].second)
    }

    @Test
    fun `chart progress total is capped at the paging limit and later page failure keeps partial`() = runBlocking {
        val seen = mutableListOf<SeasonalChartProgress>()
        val outcome = collectSeasonalChartPages(
            maxPages = 2,
            perPage = 2,
            fetchPage = { page ->
                if (page == 1) Triple(listOf(result("a"), result("b")), true, 999)
                else throw IllegalStateException("timeout")
            },
        ) { _, progress -> seen += progress }
        assertEquals(listOf("a", "b"), outcome.results.map { it.sourceId })
        // Hunt7 B1: the partial is kept for display but marked
        // incomplete, so it can never be cached as a fresh lineup.
        assertFalse(outcome.complete)
        // Never promise more than the 2x2 cap can deliver.
        assertEquals(4, seen.single().totalCount)
        assertEquals(4, outcome.totalCount)
    }

    @Test
    fun `later page cancellation propagates instead of partial success`() = runBlocking {
        try {
            collectSeasonalChartPages(
                maxPages = 6,
                perPage = 2,
                fetchPage = { page ->
                    if (page == 1) Triple(listOf(result("a")), true, 5)
                    else throw CancellationException("cancelled")
                },
            )
            fail("cancellation must propagate")
        } catch (e: CancellationException) {
            // expected (hunt7 B1)
        }
    }

    @Test
    fun `page one failure still throws`() = runBlocking {
        try {
            collectSeasonalChartPages(
                maxPages = 6,
                perPage = 2,
                fetchPage = { throw IllegalStateException("offline") },
            )
            fail("page 1 failure must throw")
        } catch (e: IllegalStateException) {
            assertEquals("offline", e.message)
        }
    }

    @Test
    fun `cache key distinguishes season and year`() {
        assertEquals("WINTER-2027", SeasonalSelection(AnimeSeason.WINTER, 2027).cacheKey)
        assertEquals("FALL-2015", SeasonalSelection(AnimeSeason.FALL, 2015).cacheKey)
    }
}
