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
import com.seriee.app.data.SeasonalChartOutcome
import com.seriee.app.data.SeasonalChartProgress
import com.seriee.app.data.SeasonalSelection
import com.seriee.app.data.SeasonalSort
import com.seriee.app.data.chartView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Discover tab cache extracted from SerieeViewModel (tech-stack Task 4):
 * per-mode results, loading/failed flags, and per-mode scroll states.
 * Behavior identical to the former ViewModel members; the ViewModel
 * delegates here.
 *
 * Hunt round 7 (B1-B5): a lineup whose later pages failed is partial —
 * shown with a partial-failed banner, never cached as fresh; a queued
 * force-refresh remembers its target season/mode and is dropped if the
 * user moved on instead of force-loading (and Data-Saver-bypassing)
 * whatever is now on screen; deferred/failed/partial/progress state
 * is kept per season/mode and restored on return.
 */
internal class DiscoverStateHolder(
    private val metadataRepo: MetadataRepository,
    private val scope: CoroutineScope,
    // Loader seams so holder state rules are unit-testable without the
    // network; production defaults delegate to the repository.
    private val chartLoader: suspend (
        SeasonalSelection,
        (List<MetadataResult>, SeasonalChartProgress) -> Unit,
    ) -> Result<SeasonalChartOutcome> = { selection, onProgress ->
        metadataRepo.seasonalChart(selection, onProgress = onProgress)
    },
    private val trendingLoader: suspend () -> Result<List<MetadataResult>> = {
        metadataRepo.discoverTrending()
    },
    private val seasonalLoader: suspend (
        (List<MetadataResult>, SeasonalChartProgress) -> Unit,
    ) -> Result<SeasonalChartOutcome> = { onProgress ->
        metadataRepo.discoverSeasonal(onProgress)
    },
    /** Clock seam so cache-TTL / failure-backoff rules are testable. */
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    /** Data saver (#18): false defers automatic loads; force bypasses.
     *  Last parameter: the ViewModel passes it as a trailing lambda. */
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
    /**
     * This Season is showing an incomplete lineup because a later
     * page failed (hunt7 B1): the banner must say partial, not stale,
     * and the lineup was not cached as fresh.
     */
    private var seasonalPartialFailed by mutableStateOf(false)
    val discoverPartialFailed: Boolean
        get() = discoverMode == 1 && seasonalPartialFailed
    private val discoverLoadedAt = mutableMapOf<Int, Long>()
    // Hunt10 M8: cache identity — This Season is only fresh for the
    // season it was loaded in; Trending only for its local day.
    private val discoverLoadedIdentity = mutableMapOf<Int, String>()
    private val discoverRetryUntil = mutableMapOf<Int, Long>()
    private val chartRetryUntil = mutableMapOf<String, Long>()
    private val discoverFailedAt = mutableMapOf<Int, Long>()
    private val discoverFailedModes = mutableSetOf<Int>()
    /** In-flight paging progress per mode, restored on mode return. */
    private val discoverProgressByMode = mutableMapOf<Int, SeasonalChartProgress>()

    /**
     * Mode a forced refresh was requested for while a load was in
     * flight (issue #289, hunt7 B2). Identity, not a boolean: if the
     * user has since switched mode/season the queued force is dropped
     * instead of bypassing Data Saver for a target never refreshed.
     */
    private var pendingForceMode: Int? = null

    /**
     * Cross-load gate (hunt8 C12): Chart and Discover paging share
     * one AniList load at a time — switching mode mid-load used to
     * start a second multi-page load in parallel (429 risk). A load
     * requested while the other side is paging is remembered here
     * (with its force flag) and run when that load finishes, if its
     * target is still on screen.
     */
    private var pendingDiscoverLoadForce: Boolean? = null
    private var pendingChartLoadForce: Boolean? = null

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
    /** True while the selection still tracks "current season". */
    private var chartSelectionIsCurrent = true

    /** Re-anchors a tracking selection after a season boundary. */
    private fun reanchorChartSelection() {
        if (!chartSelectionIsCurrent) return
        val current = SeasonalSelection.current()
        if (current != chartSelection) chartSelection = current
    }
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
    /** Selections whose last load failed / came back partial (B4). */
    private val chartFailedKeys = mutableSetOf<String>()
    /**
     * Partial lineup (results to honest total) per selection, kept
     * while its load is still paging and after a partial failure, so
     * leaving and returning restores it instead of a bare skeleton
     * (B5) or an empty grid (B1/B4). Never a fresh-cache entry.
     */
    private val chartPartialByKey = mutableMapOf<String, Pair<List<MetadataResult>, Int?>>()
    /** In-flight paging progress per selection, restored on return. */
    private val chartProgressByKey = mutableMapOf<String, SeasonalChartProgress>()

    /**
     * Caps per-selection state (hunt8 C12): each cached lineup is
     * up to ~300 results, and the maps grew per season/year for the
     * process lifetime. Eldest entries (never the selection on
     * screen) evict beyond [MAX_CHART_CACHE_ENTRIES].
     */
    private fun trimChartMaps() {
        fun <V> trim(map: MutableMap<String, V>) {
            while (map.size > MAX_CHART_CACHE_ENTRIES) {
                val eldest = map.keys.firstOrNull {
                    it != chartSelection.cacheKey
                } ?: break
                map.remove(eldest)
            }
        }
        trim(chartCache)
        trim(chartPartialByKey)
        trim(chartProgressByKey)
        trim(chartFailedAt)
        while (chartFailedKeys.size > MAX_CHART_CACHE_ENTRIES) {
            val eldest = chartFailedKeys.firstOrNull {
                it != chartSelection.cacheKey
            } ?: break
            chartFailedKeys.remove(eldest)
        }
    }

    /**
     * Selection a forced chart refresh was requested for while a load
     * was in flight (#516, hunt7 B2); dropped if no longer on screen.
     */
    private var pendingChartForceSelection: SeasonalSelection? = null

    /**
     * The chart is showing an incomplete lineup (later page failed,
     * no complete cache to fall back on): banner says partial.
     */
    val chartPartialFailed: Boolean
        get() = chartFailed &&
            chartCache[chartSelection.cacheKey] == null &&
            chartPartialByKey[chartSelection.cacheKey] != null

    /**
     * Unfiltered lineup size for the "showing X of Y" honesty label.
     * While pages are still arriving — and after a partial failure —
     * Y is AniList's season total, not the partial count: "Showing 50
     * of 50" would claim the lineup is complete when it is not (B1).
     */
    val chartTotalCount: Int
        get() = (chartProgress?.totalCount
            ?: chartPartialByKey[chartSelection.cacheKey]?.second
            ?: chartResults.size).coerceAtLeast(chartResults.size)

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

    fun shiftChartYear(delta: Int) = selectChartSelection(
        chartSelection.copy(
            year = (chartSelection.year + delta).coerceIn(
                SeasonalSelection.MIN_CHART_YEAR,
                SeasonalSelection.current().year + 1,
            )
        )
    )

    /** Steps whole seasons, wrapping years (FALL 2026 + 1 = WINTER 2027). */
    fun shiftChartSeason(steps: Int) =
        selectChartSelection(chartSelection.shifted(steps))

    fun selectChartYear(year: Int) = selectChartSelection(
        chartSelection.copy(
            year = year.coerceIn(
                SeasonalSelection.MIN_CHART_YEAR,
                SeasonalSelection.current().year + 1,
            )
        )
    )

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
        val clamped = selection.copy(
            year = selection.year.coerceIn(
                SeasonalSelection.MIN_CHART_YEAR,
                SeasonalSelection.current().year + 1,
            )
        )
        chartSelectionIsCurrent = clamped == SeasonalSelection.current()
        if (clamped == chartSelection) return
        chartSelection = clamped
        val selection = clamped
        // Filters survive season/year changes: the active-filter summary
        // and the empty state's reset action keep a no-match grid explained.
        // Failed/partial/progress state belongs to the selection (B4/B5):
        // returning to a failed season shows failed, returning to a
        // still-loading one restores its partial pages and count.
        chartFailed = selection.cacheKey in chartFailedKeys
        chartDeferred = false
        chartProgress = chartProgressByKey[selection.cacheKey]
        chartResults = chartCache[selection.cacheKey]?.first
            ?: chartPartialByKey[selection.cacheKey]?.first
            ?: emptyList()
        loadChart()
    }

    private fun discoverIdentity(mode: Int): String = if (mode == 1) {
        SeasonalSelection.current().cacheKey
    } else {
        java.time.LocalDate.now().toString()
    }

    fun loadChart(force: Boolean = false) {
        reanchorChartSelection()
        if (discoverLoading && !chartLoading) {
            // Shared AniList gate (hunt8 C12): run after the
            // Discover load finishes instead of paging in parallel.
            pendingChartLoadForce =
                (pendingChartLoadForce ?: false) || force
            return
        }
        if (chartLoading) {
            // Pull-to-refresh during a load used to be swallowed; queue
            // it for the selection on screen now (#516, hunt7 B2). The
            // in-flight load's own partial/progress state is untouched,
            // so returning to a loading season keeps both (B5).
            if (force) pendingChartForceSelection = chartSelection
            return
        }
        val selection = chartSelection
        val key = selection.cacheKey
        val now = nowMs()
        // Server-requested retry delay blocks even force-refresh
        // spam against a rate-limited AniList (hunt10 M9).
        if (RefreshPolicy.isDiscoverRetryBlocked(chartRetryUntil[key] ?: 0L, now)) {
            chartFailed = true
            chartDeferred = !force && !backgroundLoadAllowed() &&
                chartResults.isEmpty()
            return
        }
        val cached = chartCache[key]
        // A fresh complete cache must not shield a later partial/failed
        // refresh from auto-retry (hunt8 C2): once the failure backoff
        // has expired, fall through and reload instead of serving the
        // fresh cache until the 6 h TTL runs out.
        val chartRetryDue = key in chartFailedKeys &&
            !RefreshPolicy.isDiscoverFailureBackedOff(chartFailedAt[key] ?: 0L, now)
        if (!force && !chartRetryDue && cached != null &&
            RefreshPolicy.isDiscoverCacheFresh(cached.second, now)
        ) {
            chartResults = cached.first
            chartDeferred = false
            chartFailed = key in chartFailedKeys
            return
        }
        // Data saver on metered data (#516): the chart auto-load used
        // to bypass the gate loadDiscover honours, so entering Chart
        // mode or changing season/year spent mobile data. Serve the
        // cache (possibly stale) instead; force still bypasses.
        if (!force && !backgroundLoadAllowed()) {
            val partial = chartPartialByKey[key]
            if (cached != null) chartResults = cached.first
            else if (partial != null) chartResults = partial.first
            // No cache or partial to serve: mark deferred so the UI
            // explains the hold instead of a misleading empty chart.
            chartDeferred = cached == null && partial == null
            chartFailed = key in chartFailedKeys
            return
        }
        if (!force && RefreshPolicy.isDiscoverFailureBackedOff(chartFailedAt[key] ?: 0L, now)) {
            // The gate opened (Wi-Fi back) but failure backoff still
            // applies: clear any deferred hold so the UI shows the
            // failed state, not a stuck Data Saver screen (B3), and
            // restore this selection's failed flag (B4).
            chartDeferred = false
            chartFailed = key in chartFailedKeys
            return
        }
        chartLoading = true
        chartDeferred = false
        chartProgress = null
        chartProgressByKey.remove(key)
        // Publish partial pages only into an empty grid: a refresh of
        // a full cached lineup keeps the old grid (with the progress
        // banner counting) instead of shrinking to page 1 and growing
        // back under the user's scroll position. A grid showing an
        // earlier partial is replaced page by page — it is already
        // known-incomplete. Partials are never written to the fresh
        // cache — only a complete final lineup is, below.
        var publishedPartial = false
        val replacingPartial = cached == null && chartPartialByKey[key] != null
        scope.launch {
            try {
                chartLoader(selection) { partial, progress ->
                    // Keep the partial per selection even while another
                    // season is on screen, so returning restores it (B5).
                    chartPartialByKey[key] = partial to progress.totalCount
                    if (progress.hasMore) chartProgressByKey[key] = progress
                    else chartProgressByKey.remove(key)
                    if (chartSelection == selection) {
                        if (chartResults.isEmpty() || publishedPartial || replacingPartial) {
                            chartResults = partial
                            publishedPartial = true
                        }
                        chartProgress = if (progress.hasMore) progress else null
                    }
                }.onSuccess { outcome ->
                    if (outcome.complete) {
                        chartCache[key] = outcome.results to nowMs()
                        chartFailedAt.remove(key)
                        chartFailedKeys.remove(key)
                        chartPartialByKey.remove(key)
                        if (chartSelection == selection) {
                            chartResults = outcome.results
                            chartFailed = false
                        }
                    } else {
                        // Partial lineup (B1): show it with the partial
                        // banner and retry, stamp failure backoff, and
                        // never cache it as fresh for the 6 h TTL. A
                        // complete cached lineup stays on screen instead
                        // (stale banner) when one exists.
                        chartFailedAt[key] = nowMs()
                        chartFailedKeys.add(key)
                        chartPartialByKey[key] = outcome.results to outcome.totalCount
                        if (chartSelection == selection) {
                            if (cached == null || publishedPartial || replacingPartial) {
                                chartResults = outcome.results
                            }
                            chartFailed = true
                        }
                    }
                }.onFailure { error ->
                    chartRetryUntil[key] = RefreshPolicy.discoverRetryUntil(
                        nowMs(),
                        (error as? com.seriee.app.data.MetadataHttpException)
                            ?.retryAfterMs,
                    )
                    chartFailedAt[key] = nowMs()
                    chartFailedKeys.add(key)
                    if (chartSelection == selection) chartFailed = true
                }
            } catch (e: CancellationException) {
                chartLoading = false
                throw e
            }
            trimChartMaps()
            chartLoading = false
            chartProgressByKey.remove(key)
            if (chartSelection == selection) chartProgress = null
            val pending = pendingChartForceSelection
            pendingChartForceSelection = null
            when {
                // Queued force runs only for the season it was asked
                // on, while that season is still on screen (B2).
                pending != null && pending == chartSelection && discoverMode == 2 ->
                    loadChart(force = true)
                // Selection changed mid-load: serve the new one from
                // cache or fetch it now under the normal gates (the
                // guard above skipped it while loading).
                chartSelection != selection -> loadChart()
                // A queued force for another season/mode is dropped.
            }
            // Shared gate: a Discover load queued behind this chart
            // load runs now if Discover is back on screen (C12).
            val pendingDiscover = pendingDiscoverLoadForce
            if (pendingDiscover != null && discoverMode != 2 &&
                !chartLoading && !discoverLoading
            ) {
                pendingDiscoverLoadForce = null
                loadDiscover(force = pendingDiscover)
            } else if (discoverMode == 2) {
                pendingDiscoverLoadForce = null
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
        // Restore this mode's in-flight paging count instead of
        // blanking it until the next page lands.
        discoverProgress = discoverProgressByMode[mode]
        if (mode == 2) loadChart() else loadDiscover()
    }

    fun loadDiscover(force: Boolean = false) {
        reanchorChartSelection()
        if (discoverMode == 2) {
            loadChart(force)
            return
        }
        val mode = discoverMode
        if (chartLoading && !discoverLoading) {
            pendingDiscoverLoadForce =
                (pendingDiscoverLoadForce ?: false) || force
            return
        }
        if (discoverLoading) {
            // Pull-to-refresh during a load used to be swallowed; queue
            // it for the mode on screen now (#289, hunt7 B2).
            if (force) pendingForceMode = mode
            return
        }
        val now = nowMs()
        if (RefreshPolicy.isDiscoverRetryBlocked(discoverRetryUntil[mode] ?: 0L, now)) {
            discoverFailed = true
            // Deferred only while the Data Saver gate is closed;
            // gate opening clears it even inside retry backoff.
            discoverDeferred = !force && !backgroundLoadAllowed() &&
                discoverResultsFor(mode).isEmpty()
            return
        }
        // Fresh cache first, like the chart (B3): a lineup that loaded
        // successfully — even an empty one — is not "deferred" just
        // because the network turned metered afterwards. But a fresh
        // cache must not shield a later partial/failed refresh from
        // auto-retry once its backoff expires (hunt8 C2, as chart).
        val discoverRetryDue = mode in discoverFailedModes &&
            !RefreshPolicy.isDiscoverFailureBackedOff(discoverFailedAt[mode] ?: 0L, now)
        if (!force && !discoverRetryDue &&
            discoverLoadedIdentity[mode] == discoverIdentity(mode) &&
            RefreshPolicy.isDiscoverCacheFresh(discoverLoadedAt[mode] ?: 0L, now)
        ) {
            discoverDeferred = false
            return
        }
        // Data saver on metered data: keep serving the cache instead
        // of spending mobile data automatically. With no cache, mark
        // deferred so the UI explains the hold (Load now / Wi-Fi)
        // instead of a misleading "nothing to discover" empty state.
        if (!force && !backgroundLoadAllowed()) {
            discoverDeferred = discoverResultsFor(mode).isEmpty()
            discoverFailed = mode in discoverFailedModes
            return
        }
        if (!force && RefreshPolicy.isDiscoverFailureBackedOff(discoverFailedAt[mode] ?: 0L, now)) {
            // Gate opened but backoff remains: clear the deferred hold
            // so Wi-Fi returning does not leave a stuck Data Saver
            // screen (B3); the failed state shows instead.
            discoverDeferred = false
            discoverFailed = mode in discoverFailedModes
            return
        }
        discoverLoading = true
        discoverDeferred = false
        discoverProgress = null
        discoverProgressByMode.remove(mode)
        // Same partial rule as the chart: page 1 replaces the skeleton
        // immediately, but a refresh keeps the full old list until the
        // new lineup is complete. Partials never stamp the cache TTL.
        var publishedPartial = false
        val replacingPartial = mode == 1 && seasonalPartialFailed
        scope.launch {
            try {
                if (mode == 0) {
                    trendingLoader().onSuccess {
                        discoverTrending = it
                        discoverLoadedAt[mode] = nowMs()
                        discoverLoadedIdentity[mode] = discoverIdentity(mode)
                        discoverRetryUntil.remove(mode)
                        discoverFailedAt.remove(mode)
                        discoverFailedModes.remove(mode)
                        if (discoverMode == mode) discoverFailed = false
                    }.onFailure { error ->
                        discoverRetryUntil[mode] = RefreshPolicy.discoverRetryUntil(
                            nowMs(),
                            (error as? com.seriee.app.data.MetadataHttpException)
                                ?.retryAfterMs,
                        )
                        // Stamp the failure for backoff and surface it even when
                        // a cached list is shown (as a stale-data banner), so a
                        // silent failure no longer looks like fresh data (#289).
                        discoverFailedAt[mode] = nowMs()
                        discoverFailedModes.add(mode)
                        if (discoverMode == mode) discoverFailed = true
                    }
                } else {
                    seasonalLoader { partial, progress ->
                        if (progress.hasMore) discoverProgressByMode[mode] = progress
                        else discoverProgressByMode.remove(mode)
                        if (discoverMode == mode) {
                            if (discoverSeasonal.isEmpty() || publishedPartial || replacingPartial) {
                                discoverSeasonal = partial
                                publishedPartial = true
                            }
                            discoverProgress = if (progress.hasMore) progress else null
                        }
                    }.onSuccess { outcome ->
                        if (outcome.complete) {
                            discoverSeasonal = outcome.results
                            discoverLoadedAt[mode] = nowMs()
                            discoverLoadedIdentity[mode] = discoverIdentity(mode)
                            discoverRetryUntil.remove(mode)
                            discoverFailedAt.remove(mode)
                            discoverFailedModes.remove(mode)
                            seasonalPartialFailed = false
                            if (discoverMode == mode) discoverFailed = false
                        } else {
                            // Partial lineup (B1): banner + retry +
                            // backoff, and no fresh-cache stamp, so the
                            // next auto-load retries instead of serving
                            // the subset for 6 h. A complete earlier
                            // list stays on screen (stale banner).
                            discoverFailedAt[mode] = nowMs()
                            discoverFailedModes.add(mode)
                            if (discoverSeasonal.isEmpty() || publishedPartial || replacingPartial) {
                                discoverSeasonal = outcome.results
                                seasonalPartialFailed = true
                            }
                            if (discoverMode == mode) discoverFailed = true
                        }
                    }.onFailure { error ->
                        discoverRetryUntil[mode] = RefreshPolicy.discoverRetryUntil(
                            nowMs(),
                            (error as? com.seriee.app.data.MetadataHttpException)
                                ?.retryAfterMs,
                        )
                        discoverFailedAt[mode] = nowMs()
                        discoverFailedModes.add(mode)
                        if (discoverMode == mode) discoverFailed = true
                    }
                }
            } catch (e: CancellationException) {
                discoverLoading = false
                throw e
            }
            discoverLoading = false
            discoverProgressByMode.remove(mode)
            if (discoverMode == mode) discoverProgress = null
            val pending = pendingForceMode
            pendingForceMode = null
            when {
                // Queued force runs only if its mode is still on
                // screen; a mode/season switch drops it (B2) and the
                // new target loads under the normal gates below.
                pending != null && pending == discoverMode ->
                    loadDiscover(force = true)
                // The user switched modes while this load was in flight
                // and that load was skipped by the guard — run it now.
                discoverMode != mode -> loadDiscover()
            }
            val pendingChart = pendingChartLoadForce
            if (pendingChart != null && discoverMode == 2 &&
                !chartLoading && !discoverLoading
            ) {
                pendingChartLoadForce = null
                loadChart(force = pendingChart)
            } else if (discoverMode != 2) {
                pendingChartLoadForce = null
            }
        }
    }
}

/** Per-selection Chart cache cap (hunt8 C12). */
internal const val MAX_CHART_CACHE_ENTRIES = 8
