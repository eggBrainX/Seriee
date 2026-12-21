package com.seriee.app.feature.discover

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.seriee.app.data.AnimeSeason
import com.seriee.app.data.ChartTypeFilter
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.RefreshPolicy
import com.seriee.app.data.SeasonalChartProgress
import com.seriee.app.data.SeasonalSelection
import com.seriee.app.data.SeasonalSort
import com.seriee.app.data.chartView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Discover tab cache extracted from SerieeViewModel (tech-stack Task 4):
 * per-mode results, loading/failed flags, and per-mode scroll states.
 * Behavior identical to the former ViewModel members; the ViewModel
 * delegates here.
 */
internal class DiscoverStateHolder(
    private val metadataRepo: MetadataRepository,
    private val scope: CoroutineScope,
    /** Data saver (#18): false defers automatic loads; force bypasses. */
    private val backgroundLoadAllowed: () -> Boolean = { true },
) {

    // ---- Discover cache ---------------------------------------------------
    // Discover results live here, not in DiscoverScreen's remember state:
    // the pager disposes the Discover page on far tab jumps, which used to
    // throw the results away and refetch from AniList on every return.
    // Cached per mode; loadDiscover() is a no-op while a mode's cache is
    // fresh (see RefreshPolicy.DISCOVER_TTL_MS), refetches once it goes
    // stale — trending/seasonal must not freeze for the process lifetime —
    // and an explicit pull-to-refresh (force = true) always refetches.
    var discoverMode by mutableStateOf(0)
        private set
    var discoverTrending by mutableStateOf<List<MetadataResult>>(emptyList())
        private set
    var discoverSeasonal by mutableStateOf<List<MetadataResult>>(emptyList())
        private set
    var discoverLoading by mutableStateOf(false)
        private set
    var discoverFailed by mutableStateOf(false)
        private set
    /**
     * Data Saver held the auto-load and there is no cache to serve:
     * the UI must say so (with a Load-now action) instead of showing
     * the "nothing to discover" empty state for a load that never ran.
     */
    var discoverDeferred by mutableStateOf(false)
        private set
    /** This Season partial-load progress (null when not paging). */
    var discoverProgress by mutableStateOf<SeasonalChartProgress?>(null)
        private set
    private val discoverLoadedAt = mutableMapOf<Int, Long>()
    private val discoverFailedAt = mutableMapOf<Int, Long>()
    private val discoverFailedModes = mutableSetOf<Int>()

    /** A forced refresh requested while a load was in flight (issue #289). */
    private var pendingForceRefresh = false

    /**
     * Held here so each Discover mode keeps its own scroll position. One
     * shared state would carry Trending's position over to This season (and
     * vice versa), dropping the user halfway down a list they just opened.
     */
    private val discoverListStates = mapOf(0 to LazyListState(), 1 to LazyListState(), 2 to LazyListState())

    // ---- Seasonal chart (issue #425, mode 2) ------------------------------
    // Cached per season/year under the same Discover TTL: flipping
    // between seasons re-renders instantly instead of refetching, and a
    // stale season refetches once it passes the TTL.
    var chartSelection by mutableStateOf(SeasonalSelection.current())
        private set
    var chartSort by mutableStateOf(SeasonalSort.POPULARITY)
        private set
    var chartTypeFilter by mutableStateOf(ChartTypeFilter.ALL)
        private set
    var chartTagFilter by mutableStateOf<String?>(null)
        private set
    var chartResults by mutableStateOf<List<MetadataResult>>(emptyList())
        private set
    var chartLoading by mutableStateOf(false)
        private set
    var chartFailed by mutableStateOf(false)
        private set
    /** Data Saver held the chart auto-load with no cache to serve. */
    var chartDeferred by mutableStateOf(false)
        private set
    /** Seasonal Chart partial-load progress (null when not paging). */
    var chartProgress by mutableStateOf<SeasonalChartProgress?>(null)
        private set
    private val chartCache = mutableMapOf<String, Pair<List<MetadataResult>, Long>>()
    private val chartFailedAt = mutableMapOf<String, Long>()

    /** A forced chart refresh requested while a load was in flight (#516). */
    private var pendingChartForceRefresh = false

    /**
     * Unfiltered lineup size for the "showing X of Y" honesty label.
     * While pages are still arriving Y is AniList's season total, not
     * the partial count — "Showing 50 of 50" mid-load would claim the
     * lineup is complete when it is not.
     */
    val chartTotalCount: Int
        get() = chartProgress?.totalCount ?: chartResults.size

    // Memoised chartView (#516): display results and tag options are
    // both read on every composition, and each used to re-run the
    // sort+filter+tag scan. The cache key is the exact input tuple;
    // chartResults is replaced (never mutated) on load, so identity
    // comparison is a sound invalidation check.
    private var chartViewCacheKey: List<Any?>? = null
    private var chartViewCache: Pair<List<MetadataResult>, List<String>>? = null

    private fun chartViewCached(): Pair<List<MetadataResult>, List<String>> {
        val key = listOf(chartResults, chartSort, chartTypeFilter, chartTagFilter)
        val cached = chartViewCache
        if (cached != null && chartViewCacheKey == key) return cached
        val view = chartView(chartResults, chartSort, chartTypeFilter, chartTagFilter)
        chartViewCacheKey = key
        chartViewCache = view
        return view
    }

    /** Sorted and filtered view of the current chart selection for the grid. */
    fun chartDisplayResults(): List<MetadataResult> = chartViewCached().first

    /**
     * Tag choices for the dropdown. Derived from the full season lineup,
     * not the filtered grid, so narrowing the grid cannot hide other tags.
     */
    fun chartTagOptions(): List<String> = chartViewCached().second

    fun selectChartSeason(season: AnimeSeason) =
        selectChartSelection(chartSelection.copy(season = season))

    fun shiftChartYear(delta: Int) =
        selectChartSelection(chartSelection.copy(year = chartSelection.year + delta))

    /** Steps whole seasons, wrapping years (FALL 2026 + 1 = WINTER 2027). */
    fun shiftChartSeason(steps: Int) =
        selectChartSelection(chartSelection.shifted(steps))

    fun selectChartYear(year: Int) =
        selectChartSelection(chartSelection.copy(year = year))

    fun selectChartSort(sort: SeasonalSort) {
        chartSort = sort
    }

    fun selectChartTypeFilter(type: ChartTypeFilter) {
        chartTypeFilter = type
    }

    fun selectChartTagFilter(tag: String?) {
        chartTagFilter = tag
    }

    private fun selectChartSelection(selection: SeasonalSelection) {
        if (selection == chartSelection) return
        chartSelection = selection
        // Filters survive season/year changes: the active-filter summary
        // and the empty state's reset action keep a no-match grid explained.
        chartFailed = false
        chartDeferred = false
        chartProgress = null
        val cached = chartCache[selection.cacheKey]
        chartResults = cached?.first ?: emptyList()
        loadChart()
    }

    fun loadChart(force: Boolean = false) {
        if (chartLoading) {
            // Pull-to-refresh during a load used to be swallowed; queue
            // it like loadDiscover does (#516).
            if (force) pendingChartForceRefresh = true
            return
        }
        val selection = chartSelection
        val now = System.currentTimeMillis()
        val cached = chartCache[selection.cacheKey]
        if (!force && cached != null && RefreshPolicy.isDiscoverCacheFresh(cached.second, now)) {
            chartResults = cached.first
            chartDeferred = false
            return
        }
        // Data saver on metered data (#516): the chart auto-load used
        // to bypass the gate loadDiscover honours, so entering Chart
        // mode or changing season/year spent mobile data. Serve the
        // cache (possibly stale) instead; force still bypasses.
        if (!force && !backgroundLoadAllowed()) {
            if (cached != null) chartResults = cached.first
            // No cache to serve: mark deferred so the UI explains the
            // hold instead of rendering a misleading empty chart.
            chartDeferred = cached == null
            return
        }
        if (!force && RefreshPolicy.isDiscoverFailureBackedOff(chartFailedAt[selection.cacheKey] ?: 0L, now)) return
        chartLoading = true
        chartDeferred = false
        chartProgress = null
        // Publish partial pages only into an empty grid: a refresh of
        // a full cached lineup keeps the old grid (with the progress
        // banner counting) instead of shrinking to page 1 and growing
        // back under the user's scroll position. Partials are never
        // written to the cache — only the final lineup is, below.
        var publishedPartial = false
        scope.launch {
            metadataRepo.seasonalChart(selection) { partial, progress ->
                if (chartSelection == selection) {
                    if (chartResults.isEmpty() || publishedPartial) {
                        chartResults = partial
                        publishedPartial = true
                    }
                    chartProgress = if (progress.hasMore) progress else null
                }
            }.onSuccess {
                chartCache[selection.cacheKey] = it to System.currentTimeMillis()
                chartFailedAt.remove(selection.cacheKey)
                if (chartSelection == selection) {
                    chartResults = it
                    chartFailed = false
                }
            }.onFailure {
                chartFailedAt[selection.cacheKey] = System.currentTimeMillis()
                if (chartSelection == selection) chartFailed = true
            }
            chartLoading = false
            chartProgress = null
            when {
                pendingChartForceRefresh -> {
                    pendingChartForceRefresh = false
                    loadChart(force = true)
                }
                // Selection changed mid-load: serve the new one from
                // cache or fetch it now (the guard above skipped it
                // while loading).
                chartSelection != selection -> loadChart()
            }
        }
    }

    fun discoverListState(mode: Int): LazyListState =
        discoverListStates[mode] ?: discoverListStates.getValue(0)

    fun discoverResults(): List<MetadataResult> = discoverResultsFor(discoverMode)

    private fun discoverResultsFor(mode: Int): List<MetadataResult> =
        if (mode == 0) discoverTrending else discoverSeasonal

    fun selectDiscoverMode(mode: Int) {
        if (mode == discoverMode) return
        discoverMode = mode
        discoverFailed = mode in discoverFailedModes
        discoverDeferred = false
        discoverProgress = null
        if (mode == 2) loadChart() else loadDiscover()
    }

    fun loadDiscover(force: Boolean = false) {
        if (discoverMode == 2) {
            loadChart(force)
            return
        }
        val mode = discoverMode
        if (discoverLoading) {
            // Pull-to-refresh during a load used to be swallowed; queue
            // it so it runs when the in-flight load finishes (#289).
            if (force) pendingForceRefresh = true
            return
        }
        // Data saver on metered data: keep serving the cache instead
        // of spending mobile data automatically. With no cache, mark
        // deferred so the UI explains the hold (Load now / Wi-Fi)
        // instead of a misleading "nothing to discover" empty state.
        if (!force && !backgroundLoadAllowed()) {
            discoverDeferred = discoverResultsFor(mode).isEmpty()
            return
        }
        val now = System.currentTimeMillis()
        if (!force && RefreshPolicy.isDiscoverCacheFresh(discoverLoadedAt[mode] ?: 0L, now)) {
            discoverDeferred = false
            return
        }
        if (!force && RefreshPolicy.isDiscoverFailureBackedOff(discoverFailedAt[mode] ?: 0L, now)) return
        discoverLoading = true
        discoverDeferred = false
        discoverProgress = null
        // Same partial rule as the chart: page 1 replaces the skeleton
        // immediately, but a refresh keeps the full old list until the
        // new lineup is complete. Partials never stamp the cache TTL.
        var publishedPartial = false
        scope.launch {
            val res = if (mode == 0) {
                metadataRepo.discoverTrending()
            } else {
                metadataRepo.discoverSeasonal { partial, progress ->
                    if (discoverMode == mode) {
                        if (discoverSeasonal.isEmpty() || publishedPartial) {
                            discoverSeasonal = partial
                            publishedPartial = true
                        }
                        discoverProgress = if (progress.hasMore) progress else null
                    }
                }
            }
            res.onSuccess {
                if (mode == 0) discoverTrending = it else discoverSeasonal = it
                discoverLoadedAt[mode] = System.currentTimeMillis()
                discoverFailedAt.remove(mode)
                discoverFailedModes.remove(mode)
                if (discoverMode == mode) discoverFailed = false
            }.onFailure {
                // Stamp the failure for backoff and surface it even when
                // a cached list is shown (as a stale-data banner), so a
                // silent failure no longer looks like fresh data (#289).
                discoverFailedAt[mode] = System.currentTimeMillis()
                discoverFailedModes.add(mode)
                if (discoverMode == mode) discoverFailed = true
            }
            discoverLoading = false
            discoverProgress = null
            when {
                pendingForceRefresh -> {
                    pendingForceRefresh = false
                    loadDiscover(force = true)
                }
                // The user switched modes while this load was in flight
                // and that load was skipped by the guard — run it now.
                discoverMode != mode -> loadDiscover()
            }
        }
    }
}
