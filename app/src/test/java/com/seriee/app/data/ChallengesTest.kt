package com.seriee.app.data

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengesTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val month: YearMonth = YearMonth.of(2026, 12)

    private fun item(
        id: String,
        type: MediaType = MediaType.Series,
        currentEp: Int = 0,
        totalEp: Int = 12,
        rating: Int = 0,
        tags: List<String> = emptyList(),
        seasons: List<Season> = emptyList()
    ) = MediaItem(
        id = id,
        title = id,
        type = type,
        status = WatchStatus.Watching,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
        rating = rating,
        tags = tags,
        seasons = seasons
    )

    private fun event(
        itemId: String,
        date: LocalDate,
        type: MediaType = MediaType.Series,
        season: Int = 1,
        episode: Int = 1,
        count: Int = 1
    ) = WatchEvent(
        itemId = itemId,
        title = itemId,
        type = type,
        season = season,
        episode = episode,
        count = count,
        watchedAt = date.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
    )

    private fun progress(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        id: ChallengeId,
        forMonth: YearMonth = month
    ) = Challenges.progressForMonth(items, history, forMonth, zone)
        .first { it.id == id }

    @Test
    fun emptyHistoryIsAllZero() {
        val all = Challenges.progressForMonth(emptyList(), emptyList(), month, zone)
        assertEquals(ChallengeId.entries.size, all.size)
        assertTrue(all.all { it.current == 0 && !it.done })
        assertTrue(Challenges.earnedBadges(emptyList(), emptyList(), month, zone).isEmpty())
    }

    @Test
    fun finishSeasonIgnoresUnknownSeasonTotal() {
        // totalEp 0 (unknown) must not coerce to 1: watching episode 1
        // of an airing season is not finishing it.
        val unknown = item(
            "u", currentEp = 1, totalEp = 0,
            seasons = listOf(Season(1, 1, 0)),
        )
        val history = listOf(event("u", LocalDate.of(2026, 12, 5)))
        assertEquals(0, progress(listOf(unknown), history, ChallengeId.FinishSeason).current)
    }

    @Test
    fun streakCrossingMonthBoundaryCreditsTheMonthItCompletes() {
        val a = item("a")
        // Nov 26 .. Dec 2 daily: 7-day run completes on Dec 2.
        val history = (0..6).map { i ->
            event("a", LocalDate.of(2026, 11, 26).plusDays(i.toLong()))
        }
        val dec = progress(listOf(a), history, ChallengeId.Streak7, YearMonth.of(2026, 12))
        assertTrue(dec.done)
        val nov = progress(listOf(a), history, ChallengeId.Streak7, YearMonth.of(2026, 11))
        assertEquals(5, nov.current)
        assertTrue(!nov.done)
    }

    @Test
    fun finishSeasonNeedsFinaleEventInMonth() {
        val done = item("a", currentEp = 12, totalEp = 12)
        val history = listOf(event("a", LocalDate.of(2026, 12, 3), episode = 12))
        assertEquals(1, progress(listOf(done), history, ChallengeId.FinishSeason).current)

        // Finale watched last month does not carry into this month.
        val lastMonth = listOf(event("a", LocalDate.of(2026, 11, 30), episode = 12))
        assertEquals(0, progress(listOf(done), lastMonth, ChallengeId.FinishSeason).current)

        // Season not actually complete in the library.
        val incomplete = item("a", currentEp = 11, totalEp = 12)
        assertEquals(0, progress(listOf(incomplete), history, ChallengeId.FinishSeason).current)
    }

    @Test
    fun newGenreComparesAgainstEarlierHistory() {
        val drama = item("a", tags = listOf("Drama"))
        val horror = item("b", tags = listOf("Horror", "Drama"))
        val history = listOf(
            event("a", LocalDate.of(2026, 11, 10)),
            event("b", LocalDate.of(2026, 12, 2))
        )
        // Horror is new, Drama was already watched in November.
        assertEquals(1, progress(listOf(drama, horror), history, ChallengeId.NewGenre).current)
        // First retained month: no earlier history to compare
        // against, so NewGenre is not free (hunt10 M4).
        val first = progress(
            listOf(drama), listOf(event("a", LocalDate.of(2026, 12, 1))),
            ChallengeId.NewGenre
        )
        assertEquals(0, first.current)
        assertFalse(first.done)
    }

    @Test
    fun streakCountsLongestRunInsideMonth() {
        val a = item("a")
        val history = (1..7).map { event("a", LocalDate.of(2026, 12, it)) } +
            event("a", LocalDate.of(2026, 12, 20))
        val streak = progress(listOf(a), history, ChallengeId.Streak7)
        assertEquals(7, streak.current)
        assertTrue(streak.done)
        assertEquals(8, progress(listOf(a), history, ChallengeId.ActiveDays10).current)
    }

    @Test
    fun rate5CountsRatedTitlesWatchedThisMonth() {
        val items = (1..6).map { item("t$it", rating = if (it <= 5) 4 else 0) }
        val history = items.mapIndexed { index, it ->
            event(it.id, LocalDate.of(2026, 12, index + 1))
        }
        val rated = progress(items, history, ChallengeId.Rate5)
        assertEquals(5, rated.current)
        assertTrue(rated.done)
    }

    @Test
    fun movieNightAndEpisodesUseDistinctMoviesAndCounts() {
        val m1 = item("m1", type = MediaType.Movie, currentEp = 1, totalEp = 1)
        val m2 = item("m2", type = MediaType.Movie, currentEp = 1, totalEp = 1)
        val show = item("s")
        val history = listOf(
            event("m1", LocalDate.of(2026, 12, 5), type = MediaType.Movie),
            event("m1", LocalDate.of(2026, 12, 6), type = MediaType.Movie),
            event("m2", LocalDate.of(2026, 12, 7), type = MediaType.Movie),
            event("s", LocalDate.of(2026, 12, 8), episode = 30, count = 30)
        )
        val items = listOf(m1, m2, show)
        assertEquals(2, progress(items, history, ChallengeId.MovieNight).current)
        val episodes = progress(items, history, ChallengeId.Episodes30)
        assertEquals(30, episodes.current)
        assertTrue(episodes.done)
    }

    @Test
    fun badgesSpanMonthsNewestFirstAndResetMonthly() {
        val a = item("a", currentEp = 12, totalEp = 12, tags = listOf("Drama"))
        val history = listOf(
            event("a", LocalDate.of(2026, 11, 15), episode = 12),
            event("a", LocalDate.of(2026, 12, 15), episode = 12)
        )
        val badges = Challenges.earnedBadges(listOf(a), history, month, zone)
        val finish = badges.filter { it.id == ChallengeId.FinishSeason }
        assertEquals(
            listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)),
            finish.map { it.month }
        )
        // November is the first retained month: NewGenre not free.
        assertTrue(
            badges.none { it.id == ChallengeId.NewGenre && it.month == YearMonth.of(2026, 11) }
        )
        assertTrue(
            badges.none { it.id == ChallengeId.NewGenre && it.month == month }
        )
    }

    @Test
    fun absurdTimestampsAreIgnored() {
        val a = item("a")
        val history = listOf(
            WatchEvent("a", "a", MediaType.Series, 1, 1, 1, Long.MAX_VALUE)
        )
        assertTrue(
            Challenges.progressForMonth(listOf(a), history, month, zone)
                .all { it.current == 0 }
        )
    }
}
