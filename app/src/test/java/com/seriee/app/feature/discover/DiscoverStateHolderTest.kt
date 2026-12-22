package com.seriee.app.feature.discover

import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.SeasonalChartOutcome
import com.seriee.app.data.SeasonalChartProgress
import com.seriee.app.data.SeasonalSelection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chart data-saver gate + memoised chart view (#516), plus hunt
 * round 7 B1-B5 state rules driven through the loader seams.
 */
class DiscoverStateHolderTest {

    private fun result(id: String) = MetadataResult(
        source = "AniList",
        sourceId = id,
        title = "Title $id",
        posterUrl = "",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = emptyList(),
        streamCandidates = emptyList(),
    )

    private fun complete(vararg ids: String) =
        Result.success(SeasonalChartOutcome(ids.map { result(it) }, complete = true, totalCount = ids.size))

    private fun partial(total: Int, vararg ids: String) =
        Result.success(SeasonalChartOutcome(ids.map { result(it) }, complete = false, totalCount = total))

    private fun holder(
        chartLoader: suspend (
            SeasonalSelection,
            (List<MetadataResult>, SeasonalChartProgress) -> Unit,
        ) -> Result<SeasonalChartOutcome> = { _, _ -> complete() },
        trendingLoader: suspend () -> Result<List<MetadataResult>> = { Result.success(emptyList()) },
        seasonalLoader: suspend (
            (List<MetadataResult>, SeasonalChartProgress) -> Unit,
        ) -> Result<SeasonalChartOutcome> = { complete() },
        nowMs: () -> Long = { System.currentTimeMillis() },
        allowed: () -> Boolean = { true },
    ) = DiscoverStateHolder(
        MetadataRepository(),
        CoroutineScope(Dispatchers.Unconfined),
        chartLoader = chartLoader,
        trendingLoader = trendingLoader,
        seasonalLoader = seasonalLoader,
        backgroundLoadAllowed = allowed,
        nowMs = nowMs,
    )

    @Test
    fun chartAutoLoadRespectsDataSaver() {
        val holder = holder { false }
        // Auto-load (entering Chart mode / season change) must not
        // start a fetch while Data Saver blocks background loads.
        holder.loadChart()
        assertFalse(holder.chartLoading)
        assertTrue(holder.chartResults.isEmpty())
        holder.selectDiscoverMode(2)
        assertFalse(holder.chartLoading)
    }

    @Test
    fun dataSaverWithNoCacheIsDeferredNotEmpty() {
        val holder = holder { false }
        // No cache + Data Saver: an explicit deferred state the UI can
        // explain (with a Load-now action), not a misleading empty feed.
        holder.loadDiscover()
        assertFalse(holder.discoverLoading)
        assertTrue(holder.discoverDeferred)
        holder.loadChart()
        assertFalse(holder.chartLoading)
        assertTrue(holder.chartDeferred)
    }

    @Test
    fun chartViewIsMemoisedAcrossDisplayAndTagReads() {
        val holder = holder()
        // Same instance back: the second read did not recompute.
        assertSame(holder.chartDisplayResults(), holder.chartDisplayResults())
        assertSame(holder.chartTagOptions(), holder.chartTagOptions())
    }

    @Test
    fun partialChartIsNotCachedAsFresh() {
        var calls = 0
        val holder = holder(chartLoader = { _, _ -> calls++; partial(180, "a") })
        holder.loadChart()
        // Shown, but as partial-failed with the honest total (B1) —
        // not "Showing 1 of 1" as a complete fresh lineup.
        assertEquals(listOf("a"), holder.chartResults.map { it.sourceId })
        assertTrue(holder.chartFailed)
        assertTrue(holder.chartPartialFailed)
        assertEquals(180, holder.chartTotalCount)
        // Auto-load inside backoff does not refetch; the partial is
        // not served as fresh cache either.
        holder.loadChart()
        assertEquals(1, calls)
        // Leaving and returning restores partial + failed (B4/B5).
        holder.shiftChartSeason(1)
        assertEquals(2, calls)
        holder.shiftChartSeason(-1)
        assertTrue(holder.chartFailed)
        assertTrue(holder.chartPartialFailed)
        assertEquals(listOf("a"), holder.chartResults.map { it.sourceId })
        assertEquals(180, holder.chartTotalCount)
        assertEquals(2, calls)
        // Explicit retry (banner / pull-to-refresh) still runs.
        holder.loadChart(force = true)
        assertEquals(3, calls)
    }

    @Test
    fun partialSeasonalIsNotCachedAsFresh() {
        var calls = 0
        val holder = holder(seasonalLoader = { calls++; partial(90, "a") })
        holder.selectDiscoverMode(1)
        assertEquals(listOf("a"), holder.discoverSeasonal.map { it.sourceId })
        assertTrue(holder.discoverFailed)
        assertTrue(holder.discoverPartialFailed)
        holder.loadDiscover()
        assertEquals(1, calls)
        holder.loadDiscover(force = true)
        assertEquals(2, calls)
    }

    @Test
    fun pendingChartForceDoesNotLeakToAnotherSeason() {
        val gate = CompletableDeferred<Unit>()
        val loaded = mutableListOf<SeasonalSelection>()
        var allowed = true
        val holder = holder(
            chartLoader = { selection, _ ->
                loaded += selection
                if (loaded.size == 1) gate.await()
                complete("a")
            },
            allowed = { allowed },
        )
        val first = holder.chartSelection
        holder.loadChart()
        assertTrue(holder.chartLoading)
        // Pull-to-refresh queued for this season, then the user moves
        // to the next season on metered data with Data Saver on.
        holder.loadChart(force = true)
        holder.shiftChartSeason(1)
        allowed = false
        gate.complete(Unit)
        // The queued force must not force-load (past Data Saver) the
        // season now on screen (B2); it loads normally, i.e. defers.
        assertEquals(listOf(first), loaded)
        assertTrue(holder.chartDeferred)
        assertFalse(holder.chartLoading)
    }

    @Test
    fun pendingChartForceRunsForSameSeason() {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val holder = holder(chartLoader = { _, _ ->
            calls++
            if (calls == 1) gate.await()
            complete("a")
        })
        // Entering Chart mode starts the gated load; the queued
        // pull-to-refresh targets the season still on screen.
        holder.selectDiscoverMode(2)
        holder.loadChart(force = true)
        gate.complete(Unit)
        assertEquals(2, calls)
        assertFalse(holder.chartLoading)
        assertFalse(holder.chartFailed)
    }

    @Test
    fun pendingDiscoverForceDoesNotLeakToAnotherMode() {
        val gate = CompletableDeferred<Unit>()
        var seasonalCalls = 0
        var allowed = true
        val holder = holder(
            trendingLoader = { gate.await(); Result.success(listOf(result("t"))) },
            seasonalLoader = { seasonalCalls++; complete("a") },
            allowed = { allowed },
        )
        holder.loadDiscover()
        assertTrue(holder.discoverLoading)
        holder.loadDiscover(force = true)
        holder.selectDiscoverMode(1)
        allowed = false
        gate.complete(Unit)
        // Force was queued for Trending; This Season must load under
        // the normal Data Saver gate, not be force-loaded (B2).
        assertEquals(0, seasonalCalls)
        assertTrue(holder.discoverDeferred)
    }

    @Test
    fun deferredClearsWhenGateOpensDuringBackoff() {
        var allowed = true
        var seasonalCalls = 0
        val holder = holder(
            seasonalLoader = { seasonalCalls++; Result.failure(IllegalStateException("offline")) },
            chartLoader = { _, _ -> Result.failure(IllegalStateException("offline")) },
            allowed = { allowed },
        )
        holder.selectDiscoverMode(1)
        assertTrue(holder.discoverFailed)
        // Metered + Data Saver: deferred screen.
        allowed = false
        holder.loadDiscover()
        assertTrue(holder.discoverDeferred)
        // Wi-Fi returns inside the failure backoff: the deferred hold
        // clears and the failed state shows instead of a stuck Data
        // Saver screen (B3), without refetching early.
        allowed = true
        holder.loadDiscover()
        assertFalse(holder.discoverDeferred)
        assertTrue(holder.discoverFailed)
        assertEquals(1, seasonalCalls)

        // Same for the chart.
        holder.loadChart()
        assertTrue(holder.chartFailed)
        allowed = false
        holder.loadChart()
        assertTrue(holder.chartDeferred)
        allowed = true
        holder.loadChart()
        assertFalse(holder.chartDeferred)
        assertTrue(holder.chartFailed)
    }

    @Test
    fun freshEmptyDiscoverIsNotDeferredOnMetered() {
        var allowed = true
        val holder = holder(
            seasonalLoader = { complete() },
            allowed = { allowed },
        )
        holder.selectDiscoverMode(1)
        assertTrue(holder.discoverSeasonal.isEmpty())
        assertFalse(holder.discoverFailed)
        // The lineup loaded fine (empty season); going metered must
        // not relabel it as a Data Saver hold (B3).
        allowed = false
        holder.loadDiscover()
        assertFalse(holder.discoverDeferred)
        holder.selectDiscoverMode(0)
        holder.selectDiscoverMode(1)
        assertFalse(holder.discoverDeferred)
    }

    @Test
    fun returningToLoadingSeasonRestoresPartialAndProgress() {
        val gate = CompletableDeferred<Unit>()
        val holder = holder(chartLoader = { _, onProgress ->
            onProgress(
                listOf(result("a"), result("b")),
                SeasonalChartProgress(loadedCount = 2, totalCount = 180, page = 1, hasMore = true),
            )
            gate.await()
            complete("a", "b", "c")
        })
        holder.loadChart()
        assertEquals(listOf("a", "b"), holder.chartResults.map { it.sourceId })
        assertEquals(2, holder.chartProgress?.loadedCount)
        // Leave and return while page 2 is still in flight: the
        // partial grid and count come back, not a bare skeleton (B5).
        holder.shiftChartSeason(1)
        holder.shiftChartSeason(-1)
        assertTrue(holder.chartLoading)
        assertEquals(listOf("a", "b"), holder.chartResults.map { it.sourceId })
        assertEquals(2, holder.chartProgress?.loadedCount)
        assertEquals(180, holder.chartTotalCount)
        gate.complete(Unit)
        assertEquals(listOf("a", "b", "c"), holder.chartResults.map { it.sourceId })
        assertEquals(null, holder.chartProgress)
        assertFalse(holder.chartFailed)
    }

    @Test
    fun returningToFailedSeasonShowsFailedNotEmpty() {
        val loaded = mutableListOf<SeasonalSelection>()
        lateinit var first: SeasonalSelection
        val holder = holder(chartLoader = { selection, _ ->
            loaded += selection
            if (selection == first) Result.failure(IllegalStateException("offline"))
            else complete("b")
        })
        first = holder.chartSelection
        holder.loadChart()
        assertTrue(holder.chartFailed)
        holder.shiftChartSeason(1)
        assertFalse(holder.chartFailed)
        assertEquals(listOf("b"), holder.chartResults.map { it.sourceId })
        // Back within backoff: failed state, not an empty lineup (B4),
        // and no early refetch.
        holder.shiftChartSeason(-1)
        assertTrue(holder.chartFailed)
        assertTrue(holder.chartResults.isEmpty())
        assertEquals(2, loaded.size)
    }

    @Test
    fun freshChartCacheDoesNotShieldPartialFailureFromRetry() {
        // Hunt8 C2: complete lineup cached, forced refresh an hour
        // later comes back partial. The still-fresh cache must not
        // block auto-retry for the rest of the 6 h TTL — only for
        // the 5 min failure backoff.
        var now = 1_800_000_000_000L
        var calls = 0
        val holder = holder(
            chartLoader = { _, _ ->
                calls++
                if (calls == 2) partial(180, "a") else complete("a", "b")
            },
            nowMs = { now },
        )
        holder.loadChart()
        assertEquals(1, calls)
        assertFalse(holder.chartFailed)
        now += 60 * 60 * 1000L
        holder.loadChart(force = true)
        assertEquals(2, calls)
        assertTrue(holder.chartFailed)
        // Inside backoff: fresh cache served, no refetch.
        now += 4 * 60 * 1000L
        holder.loadChart()
        assertEquals(2, calls)
        // Backoff expired, cache still fresh: auto-retry runs and
        // a complete lineup clears the failed state.
        now += 2 * 60 * 1000L
        holder.loadChart()
        assertEquals(3, calls)
        assertFalse(holder.chartFailed)
    }

    @Test
    fun freshDiscoverCacheDoesNotShieldPartialFailureFromRetry() {
        // Hunt8 C2, This Season mode: same fresh-cache shield.
        var now = 1_800_000_000_000L
        var calls = 0
        val holder = holder(
            seasonalLoader = {
                calls++
                if (calls == 2) partial(90, "a") else complete("a", "b")
            },
            nowMs = { now },
        )
        holder.selectDiscoverMode(1)
        assertEquals(1, calls)
        now += 60 * 60 * 1000L
        holder.loadDiscover(force = true)
        assertEquals(2, calls)
        assertTrue(holder.discoverFailed)
        now += 4 * 60 * 1000L
        holder.loadDiscover()
        assertEquals(2, calls)
        now += 2 * 60 * 1000L
        holder.loadDiscover()
        assertEquals(3, calls)
        assertFalse(holder.discoverFailed)
    }
}
