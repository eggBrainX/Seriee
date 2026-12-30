package com.seriee.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.ActiveChartFilter
import com.seriee.app.data.AnimeSeason
import com.seriee.app.data.ChartFilterKind
import com.seriee.app.data.ChartTypeFilter
import com.seriee.app.data.activeChartFilters
import com.seriee.app.data.chartBadge
import com.seriee.app.data.chartScoreLabel
import com.seriee.app.data.LibraryMatchIndex
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.SeasonalChartProgress
import com.seriee.app.data.SeasonalSelection
import com.seriee.app.data.SeasonalSort
import com.seriee.app.data.chartYears
import kotlinx.coroutines.delay

/**
 * F5: Discover new anime from AniList — Trending now or this season's
 * popular titles — and add them straight to the library.
 *
 * The results are cached in the ViewModel (see SerieeViewModel's Discover
 * cache): this screen is disposed whenever the pager drops the page, so
 * keeping the results here made every return visit refetch from AniList.
 * Now the first visit loads, later visits render the cache instantly,
 * and pull-to-refresh is the only way to force a reload.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    list: List<MediaItem>,
    padding: PaddingValues,
    onAddFromMetadata: (MetadataResult) -> Unit,
    onRemoveFromMetadata: (MetadataResult) -> Unit = {},
    mode: Int, // 0 = Trending, 1 = this season
    onModeChange: (Int) -> Unit,
    results: List<MetadataResult>,
    loading: Boolean,
    failed: Boolean,
    onLoad: () -> Unit,
    onRefresh: () -> Unit,
    listState: LazyListState,
    chartSelection: SeasonalSelection = SeasonalSelection.current(),
    chartSort: SeasonalSort = SeasonalSort.POPULARITY,
    chartResults: List<MetadataResult> = emptyList(),
    chartLoading: Boolean = false,
    chartFailed: Boolean = false,
    chartPartialFailed: Boolean = false,
    discoverPartialFailed: Boolean = false,
    onChartSeasonShift: (Int) -> Unit = {},
    onChartYear: (Int) -> Unit = {},
    onChartSort: (SeasonalSort) -> Unit = {},
    chartTypeFilter: ChartTypeFilter = ChartTypeFilter.ALL,
    chartTagFilter: String? = null,
    onChartTypeFilter: (ChartTypeFilter) -> Unit = {},
    onChartTagFilter: (String?) -> Unit = {},
    chartTagOptions: List<String> = emptyList(),
    chartTotalCount: Int = 0,
    discoverDeferred: Boolean = false,
    discoverProgress: SeasonalChartProgress? = null,
    chartDeferred: Boolean = false,
    chartProgress: SeasonalChartProgress? = null,
    chartGridColumns: Int = 3,
    onToggleChartGridColumns: () -> Unit = {}
) {
    val p = LocalPalette.current
    // One lookup set for the whole results list; the row used to scan the
    // entire library per result to decide the Add/Added state.
    // Type is part of the identity: TMDB movie and TV ids share the
    // numeric space, so owning movie 123 must not mark TV 123 as added.
    // Exact (source, type, sourceId) plus cross-source title matching
    // (#516): the same title added from TMDB must read as "In library"
    // on its AniList card instead of duplicating.
    val matchIndex = remember(list) { LibraryMatchIndex(list) }

    // No-op once the current mode is cached (ViewModel decides).
    LaunchedEffect(Unit) { onLoad() }

    // Cold-start stage text: a bare spinner for up to ~15-30s on a bad
    // network reads as a hang, so the skeleton names what is loading
    // and, after a few seconds, admits the connection is slow.
    val anyLoading = if (mode == 2) chartLoading else loading
    var slowStage by remember { mutableStateOf(false) }
    LaunchedEffect(anyLoading) {
        slowStage = false
        if (anyLoading) {
            delay(4_000)
            slowStage = true
        }
    }
    val stageText = stringResource(
        if (slowStage) R.string.discover_loading_stage_slow
        else R.string.discover_loading_stage
    )

    // A title already in the library is removed only after this confirm:
    // tapping it in Discover must never delete by accident.
    // Identity keys are saveable so rotation keeps the confirm the
    // user was reading; the full result resolves from the cached
    // lists (hunt9 M14).
    var pendingRemovalKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRemoval by remember { mutableStateOf<MetadataResult?>(null) }
    LaunchedEffect(pendingRemovalKey, results, chartResults) {
        pendingRemoval = pendingRemovalKey?.let { key ->
            (results + chartResults).firstOrNull { discoverIdentityKey(it) == key }
        }
    }
    pendingRemoval?.let { item ->
        AlertDialog(
            shape = themedMenuShape(p),
            containerColor = p.popupContainerColor(),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { pendingRemoval = null; pendingRemovalKey = null },
            title = { Text(stringResource(R.string.discover_remove_confirm_title)) },
            text = { Text(stringResource(R.string.discover_remove_confirm_message, item.title)) },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveFromMetadata(item)
                    pendingRemoval = null; pendingRemovalKey = null
                }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null; pendingRemovalKey = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Chart cards add on tap; a stray tap used to add silently while
    // removal asked first (#516). Confirm additions from the chart
    // grid the same way (the Trending/Season rows keep their explicit
    // Add button, which needs no extra step).
    var pendingAdditionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAddition by remember { mutableStateOf<MetadataResult?>(null) }
    LaunchedEffect(pendingAdditionKey, results, chartResults) {
        pendingAddition = pendingAdditionKey?.let { key ->
            (results + chartResults).firstOrNull { discoverIdentityKey(it) == key }
        }
    }
    pendingAddition?.let { item ->
        AlertDialog(
            shape = themedMenuShape(p),
            containerColor = p.popupContainerColor(),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { pendingAddition = null; pendingAdditionKey = null },
            title = { Text(stringResource(R.string.discover_add_confirm_title)) },
            text = { Text(stringResource(R.string.discover_add_confirm_message, item.title)) },
            confirmButton = {
                TextButton(onClick = {
                    onAddFromMetadata(item)
                    pendingAddition = null; pendingAdditionKey = null
                }) {
                    Text(stringResource(R.string.discover_add_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAddition = null; pendingAdditionKey = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Duplicate (source, type, sourceId) rows would collide on the lazy
    // key and crash; blank-id rows have no identity to dedupe on, so
    // they are all kept and keyed by index below.
    val displayResults = remember(results) { results.distinctDiscoverResults() }

    Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
    // Fixed header shared by every mode: the title plus underline tabs.
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.nav_discover),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = p.text,
            modifier = Modifier.weight(1f)
        )
        if (mode == 2) {
            IconButton(onClick = onToggleChartGridColumns) {
                Icon(
                    Icons.Filled.GridView,
                    contentDescription = stringResource(R.string.chart_grid_columns_toggle),
                    tint = p.muted
                )
            }
        }
    }
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        listOf(
            0 to R.string.discover_trending,
            1 to R.string.discover_this_season,
            2 to R.string.discover_seasonal_chart
        ).forEach { (index, label) ->
            val selected = mode == index
            Text(
                stringResource(label),
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) p.text else p.muted,
                modifier = Modifier
                    // 48dp touch target + selected semantics (#516):
                    // the tab was a ~30dp clickable with Role.Tab but
                    // no selected state for TalkBack.
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = selected,
                        role = Role.Tab
                    ) { onModeChange(index) }
                    .padding(vertical = 12.dp)
                    .drawBehind {
                        if (selected) {
                            drawLine(
                                color = p.primary,
                                start = Offset(0f, size.height),
                                end = Offset(size.width, size.height),
                                strokeWidth = 2.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    PullToRefreshBox(
        isRefreshing = if (mode == 2) chartLoading && chartResults.isNotEmpty()
            else loading && results.isNotEmpty(),
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        if (mode == 2) {
            SeasonalChartSection(
                padding = padding,
                selection = chartSelection,
                sort = chartSort,
                results = chartResults,
                loading = chartLoading,
                failed = chartFailed,
                partialFailed = chartPartialFailed,
                matchIndex = matchIndex,
                totalCount = chartTotalCount,
                deferred = chartDeferred,
                progress = chartProgress,
                stageText = stageText,
                onSeasonShift = onChartSeasonShift,
                onYear = onChartYear,
                onSort = onChartSort,
                typeFilter = chartTypeFilter,
                tagFilter = chartTagFilter,
                onTypeFilter = onChartTypeFilter,
                onTagFilter = onChartTagFilter,
                tagOptions = chartTagOptions,
                columns = chartGridColumns,
                onRefresh = onRefresh,
                onAddFromMetadata = {
                    pendingAddition = it
                    pendingAdditionKey = discoverIdentityKey(it)
                },
                onRequestRemove = {
                    pendingRemoval = it
                    pendingRemovalKey = discoverIdentityKey(it)
                }
            )
        } else LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (results.isNotEmpty()) {
                // Watch Recommended (issue #600): taste-based swipe card
                // over the current lineup, above the plain results list.
                item(key = "watch-recommended", contentType = "recommended") {
                    WatchRecommendedCard(
                        list = list,
                        candidates = displayResults,
                        onAddFromMetadata = onAddFromMetadata,
                        onRemoveFromMetadata = onRemoveFromMetadata
                    )
                }
            }
            if (loading && results.isEmpty()) {
                item {
                    DiscoverLoadingSkeleton(stageText = stageText, grid = false)
                }
            } else if (discoverDeferred && results.isEmpty()) {
                // Data Saver held the load and nothing is cached: say
                // so, with a Load-now action, instead of the empty
                // feed state for a load that never ran.
                item {
                    EmptyState(
                        icon = Icons.Filled.CloudOff,
                        title = stringResource(R.string.discover_data_saver_title),
                        hint = stringResource(R.string.discover_data_saver_hint),
                        ctaLabel = stringResource(R.string.discover_load_now),
                        onCta = onRefresh,
                        modifier = Modifier.padding(top = 24.dp)
                    )
                }
            } else if (failed && results.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TimeoutCat(Modifier.size(170.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.discover_load_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.text,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onRefresh) {
                            Text(stringResource(R.string.discover_retry))
                        }
                    }
                }
            } else if (results.isEmpty()) {
                // Successful load with zero results: say so explicitly
                // instead of leaving a blank area under the header (issue #91).
                item {
                    EmptyState(
                        icon = Icons.Filled.SearchOff,
                        title = stringResource(R.string.discover_empty_title),
                        hint = stringResource(R.string.discover_empty_hint),
                        ctaLabel = stringResource(R.string.discover_retry),
                        onCta = onRefresh,
                        modifier = Modifier.padding(top = 24.dp)
                    )
                }
            }
            if (loading && results.isNotEmpty() && discoverProgress != null) {
                // Partial This Season lineup on screen, more pages in
                // flight: honest count instead of implying completeness.
                item(key = "disc-loading-more", contentType = "loading-more") {
                    LoadingMoreBanner(discoverProgress)
                }
            }
            if (failed && results.isNotEmpty()) {
                // Cached list + failed refresh: say the data may be stale
                // instead of failing silently (issue #289).
                item(key = "disc-stale", contentType = "stale") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            // Partial lineup (later page failed) is
                            // not merely stale: say titles are missing.
                            stringResource(
                                if (discoverPartialFailed) R.string.discover_partial_failed
                                else R.string.discover_stale_failed
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = p.muted,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = onRefresh) {
                            Text(stringResource(R.string.discover_retry))
                        }
                    }
                }
            }
            itemsIndexed(
                displayResults,
                key = { index, r ->
                    if (r.sourceId.isBlank()) "disc-blank-$index"
                    else "disc-${r.source}-${r.type}-${r.sourceId}"
                },
                contentType = { _, _ -> "result" }
            ) { _, r ->
                val alreadyAdded = matchIndex.contains(r)
                Row(
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = null,
                            placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                            fadeOutSpec = null
                        )
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Poster(
                        r.posterUrl,
                        Modifier.size(width = 42.dp, height = 62.dp),
                        deferOnMetered = true
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            r.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = p.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            r.year.takeIf { it.isNotBlank() },
                            r.tags.take(3).joinToString(", ").takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = p.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (p.isLiquidGlass) {
                        // Liquid Glass: the Add action is a glass pill with
                        // the same lens treatment as the primary CTA, not a
                        // solid Material button, so it blends with the rest
                        // of the glass UI.
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .liquidGlass(
                                    shape = CircleShape,
                                    tint = if (alreadyAdded) p.chip else p.primaryForeground,
                                    lens = true
                                )
                                .clickable(role = Role.Button) {
                                    if (alreadyAdded) { pendingRemoval = r; pendingRemovalKey = discoverIdentityKey(r) } else onAddFromMetadata(r)
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                stringResource(
                                    if (alreadyAdded) R.string.discover_already_added else R.string.discover_add
                                ),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (alreadyAdded) p.muted else p.onPrimary
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                if (alreadyAdded) { pendingRemoval = r; pendingRemovalKey = discoverIdentityKey(r) } else onAddFromMetadata(r)
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                stringResource(
                                    if (alreadyAdded) R.string.discover_already_added else R.string.discover_add
                                ),
                                color = if (alreadyAdded) p.muted else p.onPrimary
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }
    }
}

/** Localised label for one non-default chart filter chip. */
@Composable
private fun chartFilterLabel(filter: ActiveChartFilter): String = when (filter.kind) {
    ChartFilterKind.SORT -> stringResource(
        when (filter.label) {
            SeasonalSort.SCORE.name -> R.string.chart_sort_score
            SeasonalSort.AIRING.name -> R.string.chart_sort_airing
            else -> R.string.chart_sort_popularity
        }
    )
    ChartFilterKind.TYPE -> stringResource(
        if (filter.label == ChartTypeFilter.MOVIE.name) R.string.type_movie else R.string.type_series
    )
    ChartFilterKind.TAG -> filter.label
}

/**
 * Seasonal chart (issue #425): poster grid for one AniList season with
 * a season/year picker and popularity/score/airing sort. Tapping a
 * title adds it; tapping an added title asks before removing it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeasonalChartSection(
    padding: PaddingValues,
    selection: SeasonalSelection,
    sort: SeasonalSort,
    results: List<MetadataResult>,
    loading: Boolean,
    failed: Boolean,
    partialFailed: Boolean = false,
    matchIndex: LibraryMatchIndex,
    totalCount: Int = 0,
    deferred: Boolean = false,
    progress: SeasonalChartProgress? = null,
    stageText: String = "",
    onSeasonShift: (Int) -> Unit,
    onYear: (Int) -> Unit,
    onSort: (SeasonalSort) -> Unit,
    typeFilter: ChartTypeFilter,
    tagFilter: String?,
    onTypeFilter: (ChartTypeFilter) -> Unit,
    onTagFilter: (String?) -> Unit,
    tagOptions: List<String>,
    columns: Int,
    onRefresh: () -> Unit,
    onAddFromMetadata: (MetadataResult) -> Unit,
    onRequestRemove: (MetadataResult) -> Unit
) {
    val p = LocalPalette.current
    val current = remember(selection) { SeasonalSelection.current() }
    // The selection whose results last finished loading. While a
    // different selection is loading, whatever is in [results] cannot
    // be shown under the new season/year header — it may still be the
    // previous selection's titles, tappable and addable as if they
    // belonged to the new one — so the grid is replaced by the loading
    // state until the new selection settles. A refresh of the settled
    // selection itself keeps its grid (same titles, pull-to-refresh
    // indicator covers it). Sort needs no guard: it only re-orders
    // the same selection's results, synchronously, in the holder.
    // No stale-selection guard (#516): the holder swaps chartResults
    // to the new selection's cache (or empty) synchronously on every
    // selection change and never lets an old load overwrite it, so
    // [results] always belongs to [selection]. The old guard hid a
    // valid cached grid behind a full spinner on revisit/rotation;
    // now the cache renders with the pull-to-refresh indicator.
    val staleWhileLoading = false
    // Saveable holder (rememberLazyGridState is rememberSaveable-backed,
    // like the pickers' rememberScrollState): grid scroll survives
    // rotation, pager disposal, and the loading branch replacing the
    // grid. Hoisted above the when so the spinner interlude keeps it.
    val gridState = rememberLazyGridState()
    // Reset to the top when the season/filter/sort changes (#516):
    // changing season deep in the grid used to land mid-grid in the
    // new season. The first composition (incl. rotation restore)
    // keeps the saved position; only later changes reset.
    val gridResetKey = listOf(selection, sort, typeFilter, tagFilter)
    var lastGridResetKey by remember { mutableStateOf<List<Any?>?>(null) }
    LaunchedEffect(gridResetKey) {
        val last = lastGridResetKey
        if (last != null && last != gridResetKey) gridState.scrollToItem(0)
        lastGridResetKey = gridResetKey
    }
    val displayResults = remember(results) { results.distinctDiscoverResults() }
    // The TOP badge goes to the most popular card on screen, once.
    // Identity is the index: blank/shared sourceIds must not badge
    // every matching card (hunt9 M14).
    val topIndex = remember(displayResults) {
        displayResults.withIndex()
            .filter { it.value.popularity > 0 }
            .maxByOrNull { it.value.popularity }?.index ?: -1
    }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(4.dp))
        // One pill for both dimensions: chevrons step whole seasons (years
        // wrap), the label opens the direct year jump.
        val firstCell = SeasonalSelection(AnimeSeason.WINTER, SeasonalSelection.MIN_CHART_YEAR)
        val lastCell = SeasonalSelection(AnimeSeason.FALL, current.year + 1)
        val activeFilters = activeChartFilters(sort, typeFilter, tagFilter)
        fun clearFilter(filter: ActiveChartFilter) {
            when (filter.kind) {
                ChartFilterKind.SORT -> onSort(SeasonalSort.POPULARITY)
                ChartFilterKind.TYPE -> onTypeFilter(ChartTypeFilter.ALL)
                ChartFilterKind.TAG -> onTagFilter(null)
            }
        }
        fun resetFilters() {
            onSort(SeasonalSort.POPULARITY)
            onTypeFilter(ChartTypeFilter.ALL)
            onTagFilter(null)
        }
        var filterSheet by rememberSaveable { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center
            ) {
            Row(
                modifier = Modifier
                    .themedSurface(RoundedCornerShape(50), p.chip)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onSeasonShift(-1) }, enabled = selection != firstCell) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.chart_previous_season),
                        tint = if (selection != firstCell) p.text
                            else p.muted.copy(alpha = 0.35f)
                    )
                }
                var yearExpanded by rememberSaveable { mutableStateOf(false) }
                Box {
                    Text(
                        "${stringResource(
                            when (selection.season) {
                                AnimeSeason.WINTER -> R.string.season_winter
                                AnimeSeason.SPRING -> R.string.season_spring
                                AnimeSeason.SUMMER -> R.string.season_summer
                                AnimeSeason.FALL -> R.string.season_fall
                            }
                        )} ${selection.year}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = p.text,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.chart_select_year)
                            ) { yearExpanded = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    // ~58 years (#516): mark the active year and open
                    // scrolled to it instead of always at the newest.
                    val yearScrollState = rememberScrollState()
                    val yearDensity = androidx.compose.ui.platform.LocalDensity.current
                    LaunchedEffect(yearExpanded) {
                        if (yearExpanded) {
                            val index = chartYears(current.year)
                                .indexOf(selection.year).coerceAtLeast(0)
                            yearScrollState.scrollTo(
                                with(yearDensity) { (index * 48).dp.roundToPx() }
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = yearExpanded,
                        onDismissRequest = { yearExpanded = false },
                        scrollState = yearScrollState,
                        shape = themedMenuShape(p),
                        containerColor = p.popupContainerColor(),
                        tonalElevation = 0.dp,
                        shadowElevation = themedMenuShadow(p),
                        border = themedMenuBorder(p)
                    ) {
                        chartYears(current.year).forEach { year ->
                            val isCurrentYear = year == selection.year
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        year.toString(),
                                        fontWeight = if (isCurrentYear) {
                                            FontWeight.Bold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = if (isCurrentYear) p.primaryForeground else p.text
                                    )
                                },
                                leadingIcon = if (isCurrentYear) {
                                    {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = stringResource(
                                                R.string.chart_year_selected
                                            ),
                                            tint = p.primaryForeground,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    onYear(year)
                                    yearExpanded = false
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = { onSeasonShift(1) }, enabled = selection != lastCell) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.chart_next_season),
                        tint = if (selection != lastCell) p.text
                            else p.muted.copy(alpha = 0.35f)
                    )
                }
            }
            }
            OutlinedButton(onClick = { filterSheet = true }) {
                Icon(
                    Icons.Filled.Tune,
                    contentDescription = null,
                    tint = p.primaryForeground,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.chart_filter_button), color = p.text)
                if (activeFilters.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.size(18.dp).background(p.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            activeFilters.size.toString(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.onPrimary
                        )
                    }
                }
            }
        }
        if (filterSheet) {
            ModalBottomSheet(
                onDismissRequest = { filterSheet = false },
                shape = RoundedCornerShape(
                    topStart = if (p.isNeoBrutalist) 8.dp else 28.dp,
                    topEnd = if (p.isNeoBrutalist) 8.dp else 28.dp
                ),
                containerColor = if (p.isGlass) {
                    p.surface.copy(alpha = if (p.isLight) 0.90f else 0.84f)
                } else {
                    p.surface
                },
                tonalElevation = if (p.isNeoBrutalist || p.isMetro) {
                    0.dp
                } else {
                    androidx.compose.material3.BottomSheetDefaults.Elevation
                },
                scrimColor = Color.Black.copy(alpha = 0.55f),
                dragHandle = { ProvideUiScaleDensity { SheetDragHandle() } }
            ) {
                ProvideUiScaleDensity {
                LiquidSheetHost {
                Column(
                    Modifier
                        // Scrollable + screen-capped (#516): many genre
                        // chips at large font pushed Reset off-screen.
                        .heightIn(
                            max = androidx.compose.ui.platform.LocalConfiguration
                                .current.screenHeightDp.dp * 0.85f
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.chart_filter_sort),
                        style = MaterialTheme.typography.titleSmall,
                        color = p.muted
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            label = stringResource(R.string.chart_sort_popularity),
                            selected = sort == SeasonalSort.POPULARITY,
                            onClick = { onSort(SeasonalSort.POPULARITY) }
                        )
                        FilterChip(
                            label = stringResource(R.string.chart_sort_score),
                            selected = sort == SeasonalSort.SCORE,
                            onClick = { onSort(SeasonalSort.SCORE) }
                        )
                        FilterChip(
                            label = stringResource(R.string.chart_sort_airing),
                            selected = sort == SeasonalSort.AIRING,
                            onClick = { onSort(SeasonalSort.AIRING) }
                        )
                    }
                    Text(
                        stringResource(R.string.chart_filter_type),
                        style = MaterialTheme.typography.titleSmall,
                        color = p.muted
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            label = stringResource(R.string.chart_filter_all),
                            selected = typeFilter == ChartTypeFilter.ALL,
                            onClick = { onTypeFilter(ChartTypeFilter.ALL) }
                        )
                        FilterChip(
                            label = stringResource(R.string.type_series),
                            selected = typeFilter == ChartTypeFilter.SERIES,
                            onClick = { onTypeFilter(ChartTypeFilter.SERIES) }
                        )
                        FilterChip(
                            label = stringResource(R.string.type_movie),
                            selected = typeFilter == ChartTypeFilter.MOVIE,
                            onClick = { onTypeFilter(ChartTypeFilter.MOVIE) }
                        )
                    }
                    Text(
                        stringResource(R.string.chart_filter_tag),
                        style = MaterialTheme.typography.titleSmall,
                        color = p.muted
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            label = stringResource(R.string.chart_filter_all),
                            selected = tagFilter == null,
                            onClick = { onTagFilter(null) }
                        )
                        tagOptions.forEach { tag ->
                            FilterChip(
                                label = tag,
                                selected = tagFilter == tag,
                                onClick = { onTagFilter(tag) }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(onClick = { resetFilters() }) {
                        Text(stringResource(R.string.chart_filter_reset), color = p.text)
                    }
                }
                }
}
            }
        }
        if (activeFilters.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                activeFilters.forEach { filter ->
                    Row(
                        modifier = Modifier
                            .themedSurface(RoundedCornerShape(50), p.chip)
                            .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(chartFilterLabel(filter), fontSize = 11.sp, color = p.text)
                        Spacer(Modifier.width(2.dp))
                        // Compact clear target on purpose (user request): the
                        // chip row is a summary, and the same filters can be
                        // cleared from the sheet; the glyph stays 14dp.
                        val clearLabel = stringResource(R.string.chart_filter_clear)
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 32.dp, minHeight = 32.dp)
                                .semantics { contentDescription = clearLabel }
                                .clickable(role = Role.Button) { clearFilter(filter) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = null,
                                tint = p.muted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
        if (totalCount > 0) {
            // Honest counts (#516): filters narrow the full lineup, so
            // say how many of how many are on screen.
            Text(
                stringResource(
                    R.string.chart_showing_count,
                    displayResults.size,
                    totalCount
                ),
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        if (loading && progress != null && totalCount > 0) {
            LoadingMoreBanner(progress)
        }
        if (failed && results.isNotEmpty() && !staleWhileLoading) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    // Partial lineup (later page failed) is not merely
                    // stale: say titles are missing (hunt7 B1). The
                    // count label above already shows loaded-of-total.
                    stringResource(
                        if (partialFailed) R.string.discover_partial_failed
                        else R.string.discover_stale_failed
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = p.muted,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onRefresh) {
                    Text(stringResource(R.string.discover_retry))
                }
            }
        }
        when {
            // Skeleton only for a truly empty lineup (totalCount 0):
            // a filter matching nothing in a partial lineup must keep
            // its filter empty state, not revert to a skeleton.
            loading && totalCount == 0 && (results.isEmpty() || staleWhileLoading) ->
                DiscoverLoadingSkeleton(stageText = stageText, grid = true, columns = columns)
            deferred && totalCount == 0 && results.isEmpty() -> EmptyState(
                icon = Icons.Filled.CloudOff,
                title = stringResource(R.string.discover_data_saver_title),
                hint = stringResource(R.string.discover_data_saver_hint),
                ctaLabel = stringResource(R.string.discover_load_now),
                onCta = onRefresh,
                modifier = Modifier.padding(top = 24.dp)
            )
            failed && results.isEmpty() -> Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TimeoutCat(Modifier.size(170.dp))
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.discover_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = p.text,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onRefresh) {
                    Text(stringResource(R.string.discover_retry))
                }
            }
            results.isEmpty() -> EmptyState(
                icon = Icons.Filled.SearchOff,
                title = stringResource(R.string.discover_empty_title),
                hint = if (activeFilters.isNotEmpty()) {
                    stringResource(R.string.chart_filter_empty_hint)
                } else {
                    stringResource(R.string.discover_empty_hint)
                },
                ctaLabel = if (activeFilters.isNotEmpty()) {
                    stringResource(R.string.chart_filter_reset)
                } else {
                    stringResource(R.string.discover_retry)
                },
                onCta = if (activeFilters.isNotEmpty()) ({ resetFilters() }) else onRefresh,
                modifier = Modifier.padding(top = 24.dp)
            )
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = padding.calculateBottomPadding() + 72.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                gridItemsIndexed(
                    displayResults,
                    key = { index, r ->
                        if (r.sourceId.isBlank()) "chart-blank-$index"
                        else "chart-${r.source}-${r.type}-${r.sourceId}"
                    },
                    contentType = { _, _ -> "chart" }
                ) { index, r ->
                    val alreadyAdded = matchIndex.contains(r)
                    val badge = chartBadge(
                        r,
                        isTopPopularity = index == topIndex,
                        viewedSelection = selection
                    )
                    val scoreLabel = chartScoreLabel(r.averageScore)
                    Column(
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = null,
                                placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                                fadeOutSpec = null
                            )
                            .clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(
                                    if (alreadyAdded) R.string.chart_remove_title
                                    else R.string.chart_add_title,
                                    r.title
                                )
                            ) {
                                if (alreadyAdded) onRequestRemove(r) else onAddFromMetadata(r)
                            }
                    ) {
                        Box {
                            Poster(
                                r.posterUrl,
                                Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                                // Data Saver: same metered deferral as
                                // the Trending rows; the grid used to
                                // fetch every poster on mobile data.
                                deferOnMetered = true
                            )
                            badge?.let {
                                Text(
                                    it,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .background(p.popupContainerColor(), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            scoreLabel?.let {
                                Text(
                                    it,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .background(p.popupContainerColor(), RoundedCornerShape(50))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (alreadyAdded) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .background(p.primary, CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = p.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        stringResource(R.string.chart_in_library),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.onPrimary
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            r.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = p.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            r.nextEpisode?.takeIf { r.nextAirAt != null }?.let {
                                stringResource(R.string.chart_next_episode, it)
                            },
                            r.tags.firstOrNull()
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = p.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** How a loading placeholder takes the active theme's form. */
internal enum class LoadingPlaceholderStyle {
    /** Metro: flat accent-filled squares. */
    MetroAccent,
    /** Cyber: chamfered neon panel. */
    CyberPanel,
    /** Neo-Brutalism: thick border + hard offset shadow. */
    NeoBorder,
    /** Glass/Liquid/Frost: translucent glass (Frost matte, Liquid sheen). */
    Glass,
    /** Classic/Custom/Amoled/Material You: matte palette chip + border. */
    Matte,
}

internal fun loadingPlaceholderStyle(p: SeriePalette): LoadingPlaceholderStyle = when {
    p.isMetro -> LoadingPlaceholderStyle.MetroAccent
    p.isCyber -> LoadingPlaceholderStyle.CyberPanel
    p.isNeoBrutalist -> LoadingPlaceholderStyle.NeoBorder
    p.isGlass -> LoadingPlaceholderStyle.Glass
    else -> LoadingPlaceholderStyle.Matte
}

/**
 * One skeleton placeholder in the active theme's shape and surface.
 * Shapes go through the package [RoundedCornerShape], so Metro renders
 * squares and Cyber chamfers without call-site branching; surfaces route
 * through [liquidGlass], which itself dispatches to the Cyber neon
 * panel and the Neo-Brutalist thick-border shadow. Glass placeholders
 * are translucent palette chips, so a custom background photo shows
 * through exactly like the real cards; Metro poster placeholders are
 * accent squares like Metro tiles. No opaque container is painted
 * behind the skeleton, keeping the backdrop consistent.
 */
@Composable
private fun Modifier.loadingPlaceholder(p: SeriePalette, corner: androidx.compose.ui.unit.Dp, accent: Boolean = false): Modifier {
    val shape: Shape = when {
        p.isNeoBrutalist -> RoundedCornerShape(8.dp)
        p.isGlass -> RoundedCornerShape(corner + 4.dp)
        else -> RoundedCornerShape(corner)
    }
    return this.then(
        when (loadingPlaceholderStyle(p)) {
            LoadingPlaceholderStyle.MetroAccent -> Modifier
                .themedSurface(shape, if (accent) p.primary else p.chip)
            LoadingPlaceholderStyle.CyberPanel,
            LoadingPlaceholderStyle.NeoBorder,
            LoadingPlaceholderStyle.Glass -> Modifier.liquidGlass(
                shape = shape,
                tint = p.chip,
                blurRadius = 12.dp,
                refractionHeight = 8.dp,
                refractionAmount = 12.dp,
                chromaticAberration = false
            )
            LoadingPlaceholderStyle.Matte -> Modifier
                .themedSurface(shape, p.chip)
        }
    )
}

/**
 * Cold-start skeleton for Discover: static palette-token placeholders
 * (poster 2:3 + text bars for rows, poster cards for the chart grid)
 * under a stage line, so the first load shows the shape of what is
 * coming instead of a bare spinner. Static on purpose — no shimmer
 * animation to fight Reduce Motion or fling. TalkBack gets the stage
 * text as one polite live-region description; the placeholder boxes
 * themselves are cleared from semantics.
 */
@Composable
internal fun DiscoverLoadingSkeleton(
    stageText: String,
    grid: Boolean,
    columns: Int = 3,
) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clearAndSetSemantics {
                contentDescription = stageText
                liveRegion = LiveRegionMode.Polite
            },
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SerieeCircularProgress(
                modifier = Modifier.size(18.dp),
                color = p.primaryForeground,
                strokeWidth = if (p.isNeoBrutalist || p.isCyber) 3.dp else 2.5.dp
            )
            Text(
                stageText,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontWeight = when {
                    p.isNeoBrutalist -> FontWeight.Bold
                    p.isMetro -> FontWeight.Light
                    else -> FontWeight.Normal
                },
                color = p.muted
            )
        }
        SerieeThemedLinearProgress(modifier = Modifier.fillMaxWidth())
        if (grid) {
            repeat(2) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(columns.coerceIn(2, 3)) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f)
                                    .loadingPlaceholder(p, 10.dp, accent = true)
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth(0.85f)
                                    .height(12.dp)
                                    .loadingPlaceholder(p, 6.dp)
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(10.dp)
                                    .loadingPlaceholder(p, 5.dp)
                            )
                        }
                    }
                }
            }
        } else {
            repeat(6) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier
                            .size(width = 42.dp, height = 62.dp)
                            .loadingPlaceholder(p, 8.dp, accent = true)
                    )
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.8f)
                                .height(14.dp)
                                .loadingPlaceholder(p, 7.dp)
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(0.5f)
                                .height(11.dp)
                                .loadingPlaceholder(p, 6.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Honest partial-load banner: how many titles are on screen, of how
 * many the season has (when AniList reported a total), while later
 * pages are still arriving. Polite live region so TalkBack announces
 * the count without stealing focus from the grid.
 */
@Composable
internal fun LoadingMoreBanner(progress: SeasonalChartProgress) {
    val p = LocalPalette.current
    val text = if (progress.totalCount != null) {
        stringResource(
            R.string.discover_loading_more_count,
            progress.loadedCount,
            progress.totalCount
        )
    } else {
        stringResource(R.string.discover_loading_more, progress.loadedCount)
    }
    // The banner surface follows the theme like the skeleton: Metro
    // accent square, Cyber chamfered neon panel, Neo thick border,
    // Glass/Liquid/Frost translucent glass over the backdrop, matte
    // card otherwise.
    val bannerShape: Shape = when {
        p.isNeoBrutalist -> RoundedCornerShape(8.dp)
        p.isGlass -> RoundedCornerShape(18.dp)
        else -> RoundedCornerShape(14.dp)
    }
    val bannerSurface = when (loadingPlaceholderStyle(p)) {
        LoadingPlaceholderStyle.MetroAccent -> Modifier
            .themedSurface(bannerShape, p.primary)
        LoadingPlaceholderStyle.CyberPanel,
        LoadingPlaceholderStyle.NeoBorder,
        LoadingPlaceholderStyle.Glass -> Modifier.liquidGlass(
            shape = bannerShape,
            tint = p.card,
            blurRadius = 12.dp,
            refractionHeight = 8.dp,
            refractionAmount = 12.dp,
            chromaticAberration = false
        )
        LoadingPlaceholderStyle.Matte -> Modifier
            .themedSurface(bannerShape, p.card)
    }
    val onBanner = if (p.isMetro) p.onPrimary else p.muted
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .then(bannerSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SerieeCircularProgress(
                modifier = Modifier.size(16.dp),
                color = if (p.isMetro) p.onPrimary else p.primaryForeground,
                strokeWidth = if (p.isNeoBrutalist || p.isCyber) 3.dp else 2.5.dp
            )
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontWeight = when {
                    p.isNeoBrutalist -> FontWeight.Bold
                    p.isMetro -> FontWeight.Light
                    else -> FontWeight.Normal
                },
                color = onBanner
            )
        }
        SerieeThemedLinearProgress(
            modifier = Modifier.fillMaxWidth(),
            // On the Metro accent banner the accent fill would vanish.
            fillColor = if (p.isMetro) p.onPrimary else null,
            trackColor = if (p.isMetro) p.primary.copy(alpha = 0.45f) else null
        )
    }
}

/**
 * Drops repeated (source, type, sourceId) rows so lazy keys stay
 * unique — a duplicate key crashes the lazy layout. Rows with a blank
 * sourceId have no identity to dedupe on and are all kept; callers
 * key those by index instead.
 */
private fun List<MetadataResult>.distinctDiscoverResults(): List<MetadataResult> =
    withIndex()
        .distinctBy { (index, r) ->
            if (r.sourceId.isBlank()) "blank-$index"
            else "${r.source}-${r.type}-${r.sourceId}"
        }
        .map { it.value }

/** Stable identity for a Discover result, blank ids included. */
internal fun discoverIdentityKey(result: MetadataResult): String =
    listOf(result.source, result.type.name, result.sourceId, result.title)
        .joinToString("|")
