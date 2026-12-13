package com.seriee.app.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MetadataResult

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
    mode: Int, // 0 = Trending, 1 = this season
    onModeChange: (Int) -> Unit,
    results: List<MetadataResult>,
    loading: Boolean,
    failed: Boolean,
    onLoad: () -> Unit,
    onRefresh: () -> Unit,
    listState: LazyListState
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

    PullToRefreshBox(
        isRefreshing = loading && results.isNotEmpty(),
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
    ) {
        LazyColumn(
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
                        .horizontalScroll(rememberScrollState()),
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
            items(results, key = { "disc-${it.source}-${it.type}-${it.sourceId}" }, contentType = { "result" }) { r ->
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
                                .clickable(
                                    enabled = !alreadyAdded,
                                    role = Role.Button
                                ) { onAddFromMetadata(r) }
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
                            onClick = { onAddFromMetadata(r) },
                            enabled = !alreadyAdded,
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
