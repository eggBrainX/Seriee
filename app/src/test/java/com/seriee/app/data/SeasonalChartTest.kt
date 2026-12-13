package com.seriee.app.data

import org.junit.Assert.assertEquals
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
        val sorted = SeasonalSort.AIRING.sorted(
            listOf(
                result("a", popularity = 999),
                result("b", nextAirAt = 2_000L),
                result("c", releaseAt = 1_000L),
                result("d", nextAirAt = 500L),
            )
        )
        assertEquals(listOf("d", "c", "b", "a"), sorted.map { it.sourceId })
    }

    @Test
    fun `cache key distinguishes season and year`() {
        assertEquals("WINTER-2027", SeasonalSelection(AnimeSeason.WINTER, 2027).cacheKey)
    }
}
