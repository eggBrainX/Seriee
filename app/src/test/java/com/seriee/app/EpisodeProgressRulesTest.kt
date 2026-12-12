package com.seriee.app

import com.seriee.app.data.EpisodeFile
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.normalizeSeasons
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeProgressRulesTest {

    private fun series(
        currentEp: Int = 1,
        totalEp: Int = 5,
        seasons: List<Season> = emptyList(),
        status: WatchStatus = WatchStatus.Watching,
    ) = MediaItem(
        id = "show",
        title = "Show",
        type = MediaType.Series,
        status = status,
        poster = "",
        season = 1,
        currentEp = currentEp,
        totalEp = totalEp,
        seasons = seasons,
    )

    private fun movie(currentEp: Int = 0) = MediaItem(
        id = "film",
        title = "Film",
        type = MediaType.Movie,
        status = WatchStatus.Watching,
        poster = "",
        currentEp = currentEp,
        totalEp = 1,
    )

    @Test
    fun movie_firstIncrementCompletes() {
        val result = EpisodeProgressRules.increment(movie(), now = 123L)

        assertEquals(1, result!!.episode)
        assertEquals(1, result.item.currentEp)
        assertEquals(1, result.item.totalEp)
        assertEquals(WatchStatus.Completed, result.item.status)
        assertEquals(123L, result.item.updatedAt)
        assertFalse(EpisodeProgressRules.canIncrement(result.item))
    }

    @Test
    fun movie_alreadyWatched_hasNothingToIncrement() {
        val watched = movie(currentEp = 1)

        assertFalse(EpisodeProgressRules.canIncrement(watched))
        assertNull(EpisodeProgressRules.increment(watched))
    }

    @Test
    fun multiSeason_advancesTheFirstIncompleteSeason() {
        val item = series(
            currentEp = 10,
            totalEp = 24,
            seasons = listOf(
                Season(number = 1, currentEp = 10, totalEp = 10),
                Season(number = 2, currentEp = 0, totalEp = 12),
                Season(number = 3, currentEp = 0, totalEp = 2),
            ),
        )

        val result = EpisodeProgressRules.increment(item, now = 1L)!!

        assertEquals(2, result.season)
        assertEquals(1, result.episode)
        assertEquals(1, result.item.seasons[1].currentEp)
        assertEquals(2, result.item.season)
        assertEquals(11, result.item.currentEp)
        assertEquals(24, result.item.totalEp)
        assertEquals(WatchStatus.Watching, result.item.status)
    }

    @Test
    fun lastEpisodeOfLastSeason_completesTheItem() {
        val item = series(
            currentEp = 4,
            totalEp = 5,
            seasons = listOf(Season(number = 1, currentEp = 4, totalEp = 5)),
        )

        val result = EpisodeProgressRules.increment(item)!!

        assertEquals(5, result.item.currentEp)
        assertEquals(WatchStatus.Completed, result.item.status)
        assertFalse(EpisodeProgressRules.canIncrement(result.item))
        assertNull(EpisodeProgressRules.increment(result.item))
    }

    @Test
    fun legacyItemWithoutSeasons_keepsItsShape() {
        val item = series(currentEp = 2, totalEp = 8, seasons = emptyList())

        val result = EpisodeProgressRules.increment(item)!!

        assertEquals(3, result.item.currentEp)
        assertTrue(result.item.seasons.isEmpty())
        assertEquals(1, result.season)
        assertEquals(3, result.episode)
    }

    @Test
    fun zeroTotalSeason_isNeitherIncrementableNorAdvanceable() {
        val item = series(
            currentEp = 0,
            totalEp = 0,
            seasons = listOf(Season(number = 1, currentEp = 0, totalEp = 0)),
        )

        assertFalse(EpisodeProgressRules.canIncrement(item))
        assertNull(EpisodeProgressRules.increment(item))
    }

    @Test
    fun legacyItemAtTheEnd_doesNotAdvance() {
        val item = series(currentEp = 3, totalEp = 3, seasons = emptyList())

        assertFalse(EpisodeProgressRules.canIncrement(item))
        assertNull(EpisodeProgressRules.increment(item))
    }

    @Test
    fun movie_decrementUnwatchesAndRevertsCompletion() {
        val watched = movie(currentEp = 1).copy(status = WatchStatus.Completed)

        val result = EpisodeProgressRules.decrement(watched, now = 456L)

        assertEquals(1, result!!.episode)
        assertEquals(0, result.item.currentEp)
        assertEquals(WatchStatus.Watching, result.item.status)
        assertEquals(456L, result.item.updatedAt)
        assertFalse(EpisodeProgressRules.canDecrement(result.item))
    }

    @Test
    fun movie_notWatched_hasNothingToDecrement() {
        val unwatched = movie(currentEp = 0)

        assertFalse(EpisodeProgressRules.canDecrement(unwatched))
        assertNull(EpisodeProgressRules.decrement(unwatched))
    }

    @Test
    fun multiSeason_decrementAtSeasonBoundaryTakesBackLastEpisodeOfPreviousSeason() {
        val item = series(
            currentEp = 10,
            totalEp = 22,
            seasons = listOf(
                Season(number = 1, currentEp = 10, totalEp = 10),
                Season(number = 2, currentEp = 0, totalEp = 12),
            ),
        )

        val result = EpisodeProgressRules.decrement(item)!!

        assertEquals(1, result.season)
        assertEquals(10, result.episode)
        assertEquals(9, result.item.seasons[0].currentEp)
        assertEquals(0, result.item.seasons[1].currentEp)
        assertEquals(1, result.item.season)
        assertEquals(9, result.item.currentEp)
        assertEquals(22, result.item.totalEp)
    }

    @Test
    fun multiSeason_decrementMidProgressTakesBackLatestSeason() {
        val item = series(
            currentEp = 13,
            totalEp = 22,
            seasons = listOf(
                Season(number = 1, currentEp = 10, totalEp = 10),
                Season(number = 2, currentEp = 3, totalEp = 12),
            ),
        )

        val result = EpisodeProgressRules.decrement(item)!!

        assertEquals(2, result.season)
        assertEquals(3, result.episode)
        assertEquals(2, result.item.seasons[1].currentEp)
        assertEquals(2, result.item.season)
        assertEquals(12, result.item.currentEp)
        assertEquals(WatchStatus.Watching, result.item.status)
    }

    @Test
    fun seasons_completedItemRevertsToWatching() {
        val item = series(
            currentEp = 5,
            totalEp = 5,
            seasons = listOf(Season(number = 1, currentEp = 5, totalEp = 5)),
            status = WatchStatus.Completed,
        )

        val result = EpisodeProgressRules.decrement(item)!!

        assertEquals(5, result.episode)
        assertEquals(4, result.item.currentEp)
        assertEquals(WatchStatus.Watching, result.item.status)
        assertTrue(EpisodeProgressRules.canDecrement(result.item))
    }

    @Test
    fun legacy_decrementStepsBackOneEpisode() {
        val item = series(currentEp = 2, totalEp = 8, seasons = emptyList())

        val result = EpisodeProgressRules.decrement(item)!!

        assertEquals(1, result.item.currentEp)
        assertEquals(1, result.season)
        assertEquals(2, result.episode)
        assertEquals(WatchStatus.Watching, result.item.status)
    }

    @Test
    fun legacy_completedItemRevertsToWatching() {
        val item = series(
            currentEp = 3,
            totalEp = 3,
            seasons = emptyList(),
            status = WatchStatus.Completed,
        )

        val result = EpisodeProgressRules.decrement(item)!!

        assertEquals(2, result.item.currentEp)
        assertEquals(3, result.episode)
        assertEquals(WatchStatus.Watching, result.item.status)
    }

    @Test
    fun decrementAtZero_returnsNull() {
        val legacy = series(currentEp = 0, totalEp = 8, seasons = emptyList())
        val seasonal = series(
            currentEp = 0,
            totalEp = 10,
            seasons = listOf(Season(number = 1, currentEp = 0, totalEp = 10)),
        )

        assertFalse(EpisodeProgressRules.canDecrement(legacy))
        assertNull(EpisodeProgressRules.decrement(legacy))
        assertFalse(EpisodeProgressRules.canDecrement(seasonal))
        assertNull(EpisodeProgressRules.decrement(seasonal))
    }

    @Test
    fun multiSeason_outOfOrderAndDuplicateSeasonsAdvanceBySeasonNumber() {
        val item = series(
            currentEp = 15,
            totalEp = 25,
            seasons = listOf(
                Season(number = 2, currentEp = 3, totalEp = 12),
                Season(number = 1, currentEp = 10, totalEp = 12),
                Season(number = 1, currentEp = 11, totalEp = 13),
            ),
        )

        val result = EpisodeProgressRules.increment(item, now = 1L)!!

        assertEquals(1, result.season)
        assertEquals(12, result.episode)
        assertEquals(listOf(1, 2), result.item.seasons.map { it.number })
        assertEquals(12, result.item.seasons[0].currentEp)
        assertEquals(13, result.item.seasons[0].totalEp)
        assertEquals(15, result.item.currentEp)
        assertEquals(25, result.item.totalEp)
    }

    // Issue #370: manual progress syncs status.
    @Test
    fun increment_fromNotStartedStatusesBecomesWatching() {
        for (status in listOf(
            WatchStatus.PlanToWatch, WatchStatus.ComingSoon,
            WatchStatus.OnHold, WatchStatus.Dropped,
        )) {
            val legacy = EpisodeProgressRules.increment(
                series(currentEp = 0, totalEp = 5, status = status), now = 1L,
            )!!
            assertEquals(status.name, WatchStatus.Watching, legacy.item.status)
            val seasonal = EpisodeProgressRules.increment(
                series(
                    currentEp = 0, totalEp = 5, status = status,
                    seasons = listOf(Season(number = 1, currentEp = 0, totalEp = 5)),
                ), now = 1L,
            )!!
            assertEquals(status.name, WatchStatus.Watching, seasonal.item.status)
        }
    }

    @Test
    fun increment_toTotalCompletesFromAnyStatus_andDecrementToZeroKeepsStatus() {
        val done = EpisodeProgressRules.increment(
            series(currentEp = 4, totalEp = 5, status = WatchStatus.PlanToWatch), now = 1L,
        )!!
        assertEquals(WatchStatus.Completed, done.item.status)
        val back = EpisodeProgressRules.decrement(
            series(currentEp = 1, totalEp = 5, status = WatchStatus.Watching), now = 1L,
        )!!
        assertEquals(0, back.item.currentEp)
        assertEquals(WatchStatus.Watching, back.item.status)
    }

    // Issue #370: parse/normalize invariants.
    @Test
    fun normalizeSeasons_clampsWatchedToKnownTotal_andKeepsOneFilePerEpisode() {
        val normalized = normalizeSeasons(
            listOf(
                Season(
                    number = 1, currentEp = 30, totalEp = 12,
                    episodes = listOf(
                        EpisodeFile(number = 2, uri = "content://b", displayName = "b.mkv"),
                        EpisodeFile(number = 2, uri = "content://a", displayName = "a.mkv"),
                        EpisodeFile(number = 1, uri = "content://c", displayName = "c.mkv"),
                    ),
                ),
                // Zero total = unknown yet: progress is preserved.
                Season(number = 2, currentEp = 5, totalEp = 0),
            )
        )
        assertEquals(12, normalized[0].currentEp)
        assertEquals(listOf(1, 2), normalized[0].episodes.map { it.number })
        assertEquals(5, normalized[1].currentEp)
    }
}
