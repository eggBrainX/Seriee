package com.seriee.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.AnimeSeason
import com.seriee.app.data.ChartTypeFilter
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.SeasonalSelection
import com.seriee.app.data.SeasonalSort
import com.seriee.app.data.chartYears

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
    onChartSeason: (AnimeSeason) -> Unit = {},
    onChartYearShift: (Int) -> Unit = {},
    onChartYear: (Int) -> Unit = {},
    onChartSort: (SeasonalSort) -> Unit = {},
    chartTypeFilter: ChartTypeFilter = ChartTypeFilter.ALL,
    chartTagFilter: String? = null,
    onChartTypeFilter: (ChartTypeFilter) -> Unit = {},
    onChartTagFilter: (String?) -> Unit = {},
    chartTagOptions: List<String> = emptyList()
) {
    val p = LocalPalette.current
    // One lookup set for the whole results list; the row used to scan the
    // entire library per result to decide the Add/Added state.
    // Type is part of the identity: TMDB movie and TV ids share the
    // numeric space, so owning movie 123 must not mark TV 123 as added.
    val addedKeys = remember(list) {
        list.asSequence()
            .filter { it.sourceId.isNotBlank() }
            .map { Triple(it.source, it.sourceId, it.type) }
            .toHashSet()
    }

    // No-op once the current mode is cached (ViewModel decides).
    LaunchedEffect(Unit) { onLoad() }

    // A title already in the library is removed only after this confirm:
    // tapping it in Discover must never delete by accident.
    var pendingRemoval by remember { mutableStateOf<MetadataResult?>(null) }
    pendingRemoval?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(stringResource(R.string.discover_remove_confirm_title)) },
            text = { Text(stringResource(R.string.discover_remove_confirm_message, item.title)) },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveFromMetadata(item)
                    pendingRemoval = null
                }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Duplicate (source, type, sourceId) rows would collide on the lazy
    // key and crash; blank-id rows have no identity to dedupe on, so
    // they are all kept and keyed by index below.
    val displayResults = remember(results) { results.distinctDiscoverResults() }

    PullToRefreshBox(
        isRefreshing = if (mode == 2) chartLoading && chartResults.isNotEmpty()
            else loading && results.isNotEmpty(),
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
    ) {
        if (mode == 2) {
            SeasonalChartSection(
                padding = padding,
                selection = chartSelection,
                sort = chartSort,
                results = chartResults,
                loading = chartLoading,
                failed = chartFailed,
                addedKeys = addedKeys,
                onModeChange = onModeChange,
                onSeason = onChartSeason,
                onYearShift = onChartYearShift,
                onYear = onChartYear,
                onSort = onChartSort,
                typeFilter = chartTypeFilter,
                tagFilter = chartTagFilter,
                onTypeFilter = onChartTypeFilter,
                onTagFilter = onChartTagFilter,
                tagOptions = chartTagOptions,
                onRefresh = onRefresh,
                onAddFromMetadata = onAddFromMetadata,
                onRequestRemove = { pendingRemoval = it }
            )
        } else LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Text(
                    stringResource(R.string.nav_discover),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .horizontalScroll(rememberScrollState())
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        label = stringResource(R.string.discover_trending),
                        selected = mode == 0,
                        onClick = { onModeChange(0) }
                    )
                    FilterChip(
                        label = stringResource(R.string.discover_this_season),
                        selected = mode == 1,
                        onClick = { onModeChange(1) }
                    )
                    FilterChip(
                        label = stringResource(R.string.discover_seasonal_chart),
                        selected = mode == 2,
                        onClick = { onModeChange(2) }
                    )
                }
            }
            if (loading && results.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center
                    ) { SerieeCircularProgress() }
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
                            Text(stringResource(R.string.discover_retry), color = p.text)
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
                            stringResource(R.string.discover_stale_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = p.muted,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = onRefresh) {
                            Text(stringResource(R.string.discover_retry), color = p.text)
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
                val alreadyAdded = r.sourceId.isNotBlank() && Triple(r.source, r.sourceId, r.type) in addedKeys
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
                                    if (alreadyAdded) pendingRemoval = r else onAddFromMetadata(r)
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
                                if (alreadyAdded) pendingRemoval = r else onAddFromMetadata(r)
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

/**
 * Seasonal chart (issue #425): poster grid for one AniList season with
 * a season/year picker and popularity/score/airing sort. Tapping a
 * title adds it; titles already in the library carry an "In library"
 * badge and no longer react to taps.
 */
@Composable
private fun SeasonalChartSection(
    padding: PaddingValues,
    selection: SeasonalSelection,
    sort: SeasonalSort,
    results: List<MetadataResult>,
    loading: Boolean,
    failed: Boolean,
    addedKeys: Set<Triple<String, String, com.seriee.app.data.MediaType>>,
    onModeChange: (Int) -> Unit,
    onSeason: (AnimeSeason) -> Unit,
    onYearShift: (Int) -> Unit,
    onYear: (Int) -> Unit,
    onSort: (SeasonalSort) -> Unit,
    typeFilter: ChartTypeFilter,
    tagFilter: String?,
    onTypeFilter: (ChartTypeFilter) -> Unit,
    onTagFilter: (String?) -> Unit,
    tagOptions: List<String>,
    onRefresh: () -> Unit,
    onAddFromMetadata: (MetadataResult) -> Unit,
    onRequestRemove: (MetadataResult) -> Unit
) {
    val p = LocalPalette.current
    val current = remember { SeasonalSelection.current() }
    // The selection whose results last finished loading. While a
    // different selection is loading, whatever is in [results] cannot
    // be shown under the new season/year header — it may still be the
    // previous selection's titles, tappable and addable as if they
    // belonged to the new one — so the grid is replaced by the loading
    // state until the new selection settles. A refresh of the settled
    // selection itself keeps its grid (same titles, pull-to-refresh
    // indicator covers it). Sort needs no guard: it only re-orders
    // the same selection's results, synchronously, in the holder.
    var settledSelection by remember { mutableStateOf<SeasonalSelection?>(null) }
    LaunchedEffect(loading, selection) {
        if (!loading) settledSelection = selection
    }
    val staleWhileLoading = loading && results.isNotEmpty() &&
        settledSelection != selection
    // Saveable holder (rememberLazyGridState is rememberSaveable-backed,
    // like the pickers' rememberScrollState): grid scroll survives
    // rotation, pager disposal, and the loading branch replacing the
    // grid. Hoisted above the when so the spinner interlude keeps it.
    val gridState = rememberLazyGridState()
    val displayResults = remember(results) { results.distinctDiscoverResults() }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.nav_discover),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = p.text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(stringResource(R.string.discover_trending), false, onClick = { onModeChange(0) })
            FilterChip(stringResource(R.string.discover_this_season), false, onClick = { onModeChange(1) })
            FilterChip(stringResource(R.string.discover_seasonal_chart), true, onClick = { onModeChange(2) })
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimeSeason.entries.forEach { season ->
                FilterChip(
                    label = stringResource(
                        when (season) {
                            AnimeSeason.WINTER -> R.string.season_winter
                            AnimeSeason.SPRING -> R.string.season_spring
                            AnimeSeason.SUMMER -> R.string.season_summer
                            AnimeSeason.FALL -> R.string.season_fall
                        }
                    ),
                    selected = selection.season == season,
                    onClick = { onSeason(season) }
                )
            }
        }
        // Year stepper on its own compact row: sharing a row with the
        // season chips clipped the last chip into a dark sliver beside
        // the chevrons.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            IconButton(onClick = { onYearShift(-1) }, enabled = selection.year > SeasonalSelection.MIN_CHART_YEAR) {
                Icon(
                    Icons.Filled.ChevronLeft,
                    contentDescription = stringResource(R.string.chart_previous_year),
                    tint = p.text
                )
            }
            var yearExpanded by remember { mutableStateOf(false) }
            Box {
                Text(
                    selection.year.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.chart_select_year)
                        ) { yearExpanded = true }
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
                DropdownMenu(
                    expanded = yearExpanded,
                    onDismissRequest = { yearExpanded = false }
                ) {
                    chartYears(current.year).forEach { year ->
                        DropdownMenuItem(
                            text = { Text(year.toString()) },
                            onClick = {
                                onYear(year)
                                yearExpanded = false
                            }
                        )
                    }
                }
            }
            IconButton(onClick = { onYearShift(1) }, enabled = selection.year < current.year + 1) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = stringResource(R.string.chart_next_year),
                    tint = p.text
                )
            }
        }
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var typeExpanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { typeExpanded = true }) {
                    Text(
                        "${stringResource(R.string.chart_filter_type)}: ${stringResource(
                            when (typeFilter) {
                                ChartTypeFilter.ALL -> R.string.chart_filter_all
                                ChartTypeFilter.SERIES -> R.string.type_series
                                ChartTypeFilter.MOVIE -> R.string.type_movie
                            }
                        )}",
                        color = p.text
                    )
                }
                DropdownMenu(
                    expanded = typeExpanded,
                    onDismissRequest = { typeExpanded = false }
                ) {
                    listOf(
                        ChartTypeFilter.ALL to R.string.chart_filter_all,
                        ChartTypeFilter.SERIES to R.string.type_series,
                        ChartTypeFilter.MOVIE to R.string.type_movie,
                    ).forEach { (value, label) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            onClick = {
                                onTypeFilter(value)
                                typeExpanded = false
                            }
                        )
                    }
                }
            }
            var tagExpanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { tagExpanded = true }) {
                    Text(
                        "${stringResource(R.string.chart_filter_tag)}: ${tagFilter ?: stringResource(R.string.chart_filter_all)}",
                        color = p.text
                    )
                }
                DropdownMenu(
                    expanded = tagExpanded,
                    onDismissRequest = { tagExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chart_filter_all)) },
                        onClick = {
                            onTagFilter(null)
                            tagExpanded = false
                        }
                    )
                    tagOptions.forEach { tag ->
                        DropdownMenuItem(
                            text = { Text(tag) },
                            onClick = {
                                onTagFilter(tag)
                                tagExpanded = false
                            }
                        )
                    }
                }
            }
        }
        if (failed && results.isNotEmpty() && !staleWhileLoading) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.discover_stale_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = p.muted,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onRefresh) {
                    Text(stringResource(R.string.discover_retry), color = p.text)
                }
            }
        }
        when {
            loading && (results.isEmpty() || staleWhileLoading) -> Row(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalArrangement = Arrangement.Center
            ) { SerieeCircularProgress() }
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
                    Text(stringResource(R.string.discover_retry), color = p.text)
                }
            }
            results.isEmpty() -> EmptyState(
                icon = Icons.Filled.SearchOff,
                title = stringResource(R.string.discover_empty_title),
                hint = stringResource(R.string.discover_empty_hint),
                ctaLabel = stringResource(R.string.discover_retry),
                onCta = onRefresh,
                modifier = Modifier.padding(top = 24.dp)
            )
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 104.dp),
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
                ) { _, r ->
                    val alreadyAdded = r.sourceId.isNotBlank() &&
                        Triple(r.source, r.sourceId, r.type) in addedKeys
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
                            r.averageScore.takeIf { it > 0 }?.let {
                                stringResource(R.string.chart_score, it)
                            },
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
