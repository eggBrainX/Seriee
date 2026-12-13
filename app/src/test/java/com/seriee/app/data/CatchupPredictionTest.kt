package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchupPredictionTest {

    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun item(
        watched: Int = 4,
        total: Int = 12,
        airing: Boolean = true,
        lastAired: Int? = 8,
        nextEpisode: Int? = 9,
        nextAirAt: Long? = now + 3 * day,
        lastAiredAt: Long? = now - 4 * day,
        status: WatchStatus = WatchStatus.Watching,
        type: MediaType = MediaType.Series
    ) = MediaItem(
        id = "a",
        title = "Show",
        type = type,
        status = status,
        poster = "",
        season = 1,
        currentEp = watched,
        totalEp = total,
        seasons = listOf(Season(number = 1, currentEp = watched, totalEp = total)),
        airing = airing,
        airingStarted = true,
        nextEpisode = nextEpisode,
        nextEpisodeSeason = 1,
        nextAirAt = nextAirAt,
        lastAiredEpisode = lastAired,
        lastAiredEpisodeSeason = 1,
        lastAiredAt = lastAiredAt
    )

    private fun history(episodes: Int, spanDays: Long): List<WatchEvent> =
        (0 until episodes).map { i ->
            WatchEvent(
                itemId = "a",
                title = "Show",
                type = MediaType.Series,
                season = 1,
                episode = i + 1,
                watchedAt = now - spanDays * day + i * day
            )
        }

    @Test
    fun predictsCatchUpAccountingForWeeklyReleases() {
        // 4 behind, pace 7 episodes over ~7 days = 1/day; one more
        // episode lands in 3 days, so catch-up takes 5 days, not 4.
        val prediction = CatchupPrediction.predict(item(), history(7, 6), now)
        assertNotNull(prediction)
        assertEquals(CatchupPrediction.State.Predicted, prediction!!.state)
        assertEquals(4, prediction.behindEpisodes)
        assertEquals(now + 5 * day, prediction.predictedAt)
    }

    @Test
    fun finishedShowUsesFixedTarget() {
        val prediction = CatchupPrediction.predict(
            item(airing = false, lastAired = null, nextEpisode = null, nextAirAt = null),
            history(7, 6),
            now
        )
        assertNotNull(prediction)
        assertEquals(8, prediction!!.behindEpisodes)
        assertEquals(now + 8 * day, prediction.predictedAt)
    }

    @Test
    fun slowPaceNeverCatchesUpWhileAiring() {
        // 3 episodes over 28 days is slower than one release per week.
        val prediction = CatchupPrediction.predict(item(), history(3, 27), now)
        assertNotNull(prediction)
        assertEquals(CatchupPrediction.State.NeverAtCurrentPace, prediction!!.state)
        assertNull(prediction.predictedAt)
    }

    @Test
    fun thinHistoryIsInsufficient() {
        val prediction = CatchupPrediction.predict(item(), history(2, 1), now)
        assertNotNull(prediction)
        assertEquals(CatchupPrediction.State.InsufficientData, prediction!!.state)
        assertNull(prediction.predictedAt)
    }

    @Test
    fun caughtUpAndNonWatchingReturnNull() {
        assertNull(CatchupPrediction.predict(item(watched = 8), history(7, 6), now))
        assertNull(
            CatchupPrediction.predict(
                item(status = WatchStatus.OnHold), history(7, 6), now
            )
        )
        assertNull(
            CatchupPrediction.predict(
                item(type = MediaType.Movie), history(7, 6), now
            )
        )
    }

    @Test
    fun airingWithoutScheduleDataReturnsNull() {
        assertNull(
            CatchupPrediction.predict(
                item(lastAired = null, nextEpisode = null, nextAirAt = null),
                history(7, 6),
                now
            )
        )
    }

    @Test
    fun nextEpisodeWhoseAirTimePassedCountsAsAired() {
        val prediction = CatchupPrediction.predict(
            item(nextAirAt = now - day, lastAiredAt = now - 8 * day),
            history(7, 6),
            now
        )
        assertNotNull(prediction)
        assertEquals(5, prediction!!.behindEpisodes)
    }

    @Test
    fun multiSeasonAiredCountIsCumulative() {
        val multi = item().copy(
            seasons = listOf(
                Season(number = 1, currentEp = 12, totalEp = 12),
                Season(number = 2, currentEp = 2, totalEp = 12)
            ),
            currentEp = 2,
            totalEp = 24,
            lastAiredEpisode = 6,
            lastAiredEpisodeSeason = 2,
            nextEpisode = 7,
            nextEpisodeSeason = 2
        )
        assertEquals(18, CatchupPrediction.airedEpisodes(multi, now))
        val prediction = CatchupPrediction.predict(multi, history(7, 6), now)
        assertNotNull(prediction)
        assertEquals(4, prediction!!.behindEpisodes)
        assertTrue(prediction.pacePerDay > 0.0)
    }
}
