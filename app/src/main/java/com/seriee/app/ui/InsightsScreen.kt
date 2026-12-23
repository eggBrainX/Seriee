package com.seriee.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.Insights
import com.seriee.app.data.InsightsCalculator
import android.widget.Toast
import com.seriee.app.data.MediaItem
import com.seriee.app.data.ShareTemplates
import com.seriee.app.data.WatchEvent
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InsightsScreen(
    list: List<MediaItem>,
    history: List<WatchEvent>,
    watchDays: Set<String>,
    padding: PaddingValues,
    onOpen: (MediaItem) -> Unit,
    onAdd: () -> Unit,
    onClearHistory: () -> Unit,
    // Neighbour pages stay composed in the pager; only the current tab's
    // history BackHandler may run, or it would steal Back from the
    // visible tab (issue #349).
    isCurrentTab: Boolean = false
) {
    val p = LocalPalette.current
    val insightsLoadingText = stringResource(R.string.insights_loading)
    // Multi-pass aggregation over the whole library + history: run it
    // on a background dispatcher, cached per input snapshot, instead
    // of synchronously on first composition (including as a pager
    // neighbour). The previous result stays on screen while a pass
    // runs; until the first pass lands a loading state shows rather
    // than zeroed stats.
    // Daily/monthly/90-day windows depend on the calendar day and zone,
    // so both are part of the cache key (mirroring Calendar): without
    // them the figures froze across midnight / a timezone change until
    // the library happened to change (issue #555). The minute tick
    // only re-reads the day; it never re-runs the pass by itself.
    val insightsNow = rememberNow()
    val insightsZone = java.time.ZoneId.systemDefault()
    val insightsToday = remember(insightsNow, insightsZone) {
        todayAt(insightsNow, insightsZone)
    }
    val (computedInsights, insightsPending) = rememberBackgroundComputed(
        slot = "insights",
        keyParts = listOf(list, history, watchDays, insightsToday, insightsZone.id)
    ) {
        InsightsCalculator.calculate(list, history, watchDays, zone = insightsZone)
    }
    // Saveable so rotation/process death keep the full-history view (and
    // a pending clear confirmation) instead of dropping back to the
    // Insights list (issue #187).
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    var showJournal by rememberSaveable { mutableStateOf(false) }
    // Hoisted above the history/list switch: both scroll positions
    // survive toggling, rotation and pager disposal (issue #187).
    val insightsListState = rememberLazyListState()
    val historyListState = rememberLazyListState()

    BackHandler(enabled = isCurrentTab && showAllHistory) { showAllHistory = false }
    BackHandler(enabled = isCurrentTab && showJournal) { showJournal = false }

    if (showJournal) {
        WatchJournalView(
            items = list,
            history = history,
            padding = padding,
            onBack = { showJournal = false },
            onOpen = onOpen
        )
    } else if (showAllHistory) {
        WatchHistoryView(
            listState = historyListState,
            history = history,
            items = list,
            padding = padding,
            onBack = { showAllHistory = false },
            onOpen = onOpen,
            onClearRequest = { confirmClear = true }
        )
    } else if (computedInsights == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            SerieeLoadingRow(text = insightsLoadingText)
        }
    } else {
    val insights = computedInsights
    LazyColumn(
        state = insightsListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = padding.calculateTopPadding() + 4.dp,
            bottom = padding.calculateBottomPadding() + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (insightsPending) {
            item(key = "insights-pending", contentType = "insights-pending") {
                SerieeLoadingRow(text = insightsLoadingText)
            }
        }
        item(key = "insights-header", contentType = "insights-header") {
            Column(Modifier.fillMaxWidth().staggeredEntrance(0), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.insights_title),
                        fontSize = if (p.isMetro) 40.sp else 24.sp,
                        fontWeight = if (p.isMetro) FontWeight.Light else FontWeight.ExtraBold,
                        color = p.text,
                        modifier = Modifier.weight(1f)
                    )
                    // The add FAB is hidden on Insights, so a filled
                    // library had no Add action here (#386).
                    if (list.isNotEmpty()) {
                        TextButton(onClick = onAdd) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.add), fontSize = 13.sp)
                        }
                    }
                }
                Text(
                    stringResource(R.string.insights_subtitle),
                    fontSize = 12.sp,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.SemiBold else FontWeight.Normal,
                    color = p.muted
                )
                // F8: share the stats as an image card. Hidden while the
                // library is empty - there is nothing to share (#362).
                val shareContext = LocalContext.current
                val shareScope = rememberCoroutineScope()
                val locale = LocalConfiguration.current.primaryLocale()
                val noneFinished = stringResource(R.string.share_template_none_finished)
                val noneThisMonth = stringResource(R.string.share_template_none_this_month)
                val shareFailed = stringResource(R.string.share_card_failed)
                // Busy guard (hunt8 D15): no double-tap multi-share,
                // and no sharing possibly-stale figures while a
                // recompute is pending.
                var shareBusy by remember { mutableStateOf(false) }
                val shareEnabled = !insightsPending && !shareBusy
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (list.isNotEmpty()) {
                        TextButton(
                            enabled = shareEnabled,
                            onClick = {
                                shareBusy = true
                                shareScope.launch {
                                    try {
                                        shareStatsCard(shareContext, insights)
                                    } finally {
                                        shareBusy = false
                                    }
                                }
                            }
                        ) {
                            Text(stringResource(R.string.insights_share_button), fontSize = 13.sp)
                        }
                        // Round-3 templates (#424): most recently finished
                        // title and this month's top 5, theme-aware cards.
                        TextButton(enabled = shareEnabled, onClick = {
                            val finished = ShareTemplates.justFinished(list, history)
                            if (finished == null) {
                                Toast.makeText(shareContext, noneFinished, Toast.LENGTH_SHORT).show()
                            } else {
                                shareBusy = true
                                shareScope.launch {
                                    try {
                                    if (!shareJustFinishedCard(shareContext, finished, p)) {
                                        Toast.makeText(shareContext, shareFailed, Toast.LENGTH_SHORT).show()
                                    }
                                    } finally {
                                        shareBusy = false
                                    }
                                }
                            }
                        }) {
                            Text(stringResource(R.string.share_template_just_finished_button), fontSize = 13.sp)
                        }
                        TextButton(enabled = shareEnabled, onClick = {
                            val top = ShareTemplates.topThisMonth(list, history)
                            if (top.isEmpty()) {
                                Toast.makeText(shareContext, noneThisMonth, Toast.LENGTH_SHORT).show()
                            } else {
                                val monthLabel = java.time.YearMonth.now()
                                    .format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
                                shareBusy = true
                                shareScope.launch {
                                    try {
                                    if (!shareTopMonthCard(shareContext, top, monthLabel, p)) {
                                        Toast.makeText(shareContext, shareFailed, Toast.LENGTH_SHORT).show()
                                    }
                                    } finally {
                                        shareBusy = false
                                    }
                                }
                            }
                        }) {
                            Text(stringResource(R.string.share_template_top_month_button), fontSize = 13.sp)
                        }
                    }
                    TextButton(onClick = { showJournal = true }) {
                        Text(stringResource(R.string.journal_open), fontSize = 13.sp)
                    }
                }
            }
        }

        // Yearly Wrapped recap (issue #398). Shown whenever there is a
        // library or any retained history to recap.
        if (list.isNotEmpty() || history.isNotEmpty()) {
            item(key = "insights-wrapped", contentType = "insights-wrapped") {
                WrappedCard(items = list, history = history)
            }
        }

        if (list.isEmpty()) {
            item(key = "insights-empty", contentType = "insights-empty") {
                EmptyState(
                    icon = Icons.Filled.Insights,
                    title = stringResource(R.string.empty_library_title),
                    hint = stringResource(R.string.empty_library_hint),
                    ctaLabel = stringResource(R.string.add_first_title),
                    onCta = onAdd,
                    modifier = Modifier.padding(top = 20.dp).staggeredEntrance(1)
                )
            }
            if (insights.recent.isNotEmpty()) {
                item(key = "insights-empty-recent", contentType = "insights-empty-recent") {
                    RecentActivityCard(
                        insights = insights,
                        items = list,
                        totalEvents = history.size,
                        onOpen = onOpen,
                        onClear = { confirmClear = true },
                        onSeeAll = { showAllHistory = true }
                    )
                }
            }
        } else {
            item(key = "insights-hero", contentType = "insights-hero") { HeroCard(insights) }
            item(key = "insights-tiles", contentType = "insights-tiles") { QuickTiles(insights) }
            item(key = "insights-challenges", contentType = "insights-challenges") {
                ChallengesCard(list = list, history = history)
            }
            item(key = "insights-status", contentType = "insights-status") { StatusCard(insights) }
            item(key = "insights-ratings", contentType = "insights-ratings") { RatingsCard(insights) }
            if (insights.topTags.isNotEmpty()) {
                item(key = "insights-tags", contentType = "insights-tags") { TagsCard(insights) }
            }
            item(key = "insights-activity", contentType = "insights-activity") { ActivityCard(insights) }
            item(key = "insights-advanced", contentType = "insights-advanced") { AdvancedInsightsCard(insights) }
            item(key = "insights-recent", contentType = "insights-recent") {
                RecentActivityCard(
                    insights = insights,
                    items = list,
                    totalEvents = history.size,
                    onOpen = onOpen,
                    onClear = { confirmClear = true },
                    onSeeAll = { showAllHistory = true }
                )
            }
            item(key = "insights-footer", contentType = "insights-footer") {
                Text(
                    stringResource(R.string.insights_watch_time_note),
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                    fontSize = 11.sp,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = p.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp)
                )
            }
        }
    }
    }

    if (confirmClear) {
        if (p.isNeoBrutalist) {
            NeoBrutalistConfirmDialog(
                title = stringResource(R.string.insights_clear_history_title),
                message = stringResource(R.string.insights_clear_history_message),
                confirmLabel = stringResource(R.string.insights_clear_history_confirm),
                dismissLabel = stringResource(R.string.cancel),
                confirmColor = NeoBrutalistColors.CoralRed,
                onConfirm = {
                    confirmClear = false
                    onClearHistory()
                },
                onDismiss = { confirmClear = false }
            )
        } else {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                containerColor = p.elevated,
                titleContentColor = p.text,
                textContentColor = p.muted,
                title = { Text(stringResource(R.string.insights_clear_history_title)) },
                text = { Text(stringResource(R.string.insights_clear_history_message)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClear = false
                        onClearHistory()
                    }) {
                        Text(stringResource(R.string.insights_clear_history_confirm), color = p.dangerForeground)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClear = false }) {
                        Text(stringResource(R.string.cancel), color = p.muted)
                    }
                }
            )
        }
    }
}

@Composable
private fun HeroCard(insights: Insights) {
    val p = LocalPalette.current
    val seriesHours = insights.seriesEstimatedMinutes / 60f
    val movieHours = insights.movieEstimatedMinutes / 60f
    val locale = LocalConfiguration.current.primaryLocale()
    val seriesHoursLabel = String.format(locale, "%.1f", seriesHours)
    val movieHoursLabel = String.format(locale, "%.1f", movieHours)
    val seriesPart = pluralStringResource(
        R.plurals.insights_a11y_hero_series,
        insights.watchedEpisodes,
        insights.watchedEpisodes,
        insights.totalSeries
    )
    val moviesPart = pluralStringResource(
        R.plurals.insights_a11y_hero_movies,
        insights.moviesWatched,
        insights.moviesWatched
    )
    // Include the hours and completion figures the card shows, not just
    // the counts, so TalkBack hears the whole hero (#367).
    val heroExtra = stringResource(
        R.string.insights_a11y_hero_hours_completion,
        seriesHoursLabel, movieHoursLabel, insights.completionRate
    )
    val heroDescription = "$seriesPart, $moviesPart, $heroExtra"
    val completedLabel = pluralStringResource(
        R.plurals.insights_completed_titles,
        insights.totalTitles,
        insights.completedTitles,
        insights.totalTitles
    )

    SerieeSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = heroDescription }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${insights.watchedEpisodes}",
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text
                    )
                    Text(
                        stringResource(R.string.insights_stat_episodes).let { if (p.isNeoBrutalist) it.uppercase() else it },
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 12.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.muted
                    )
                    Text(
                        stringResource(R.string.insights_hours_value, seriesHoursLabel),
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.muted
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${insights.moviesWatched}",
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text
                    )
                    Text(
                        stringResource(R.string.insights_stat_movies_watched).let { if (p.isNeoBrutalist) it.uppercase() else it },
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 12.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.muted
                    )
                    Text(
                        stringResource(R.string.insights_hours_value, movieHoursLabel),
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.muted
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    completedLabel,
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                    fontSize = 11.sp,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = p.muted
                )
                Text(
                    "${insights.completionRate}%",
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.text
                )
            }
            GradientProgressBar(
                fraction = insights.completionRate / 100f,
                modifier = Modifier.fillMaxWidth(),
                colors = if (p.isNeoBrutalist) listOf(p.primary) else null,
                height = if (p.isNeoBrutalist) 14.dp else 7.dp
            )
        }
    }
}

@Composable
private fun MiniStat(
    label: String,
    value: String,
    neoFill: Color = NeoBrutalistColors.SkyBlue,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        val shape = RoundedCornerShape(6.dp)
        Column(
            modifier
                .clip(shape)
                .background(neoFill)
                .border(2.dp, NeoBrutalistColors.Black, shape)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                label.uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = NeoBrutalistColors.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                value,
                fontFamily = FontFamily.Monospace,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = NeoBrutalistColors.Black
            )
        }
        return
    }
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (p.isGlass) p.chip.copy(alpha = 0.55f) else p.chip)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, fontSize = 10.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
    }
}

@Composable
private fun QuickTiles(insights: Insights) {
    val locale = LocalConfiguration.current.primaryLocale()
    val seriesDescription = pluralStringResource(
        R.plurals.insights_title_count,
        insights.totalSeries,
        insights.totalSeries
    )
    val moviesDescription = pluralStringResource(
        R.plurals.insights_title_count,
        insights.totalMovies,
        insights.totalMovies
    )
    val ratingDescription = if (insights.ratedTitles == 0) {
        stringResource(R.string.rating_none)
    } else {
        String.format(locale, "%.1f", insights.averageRating)
    }
    val ratingValue = if (insights.ratedTitles == 0) "—" else ratingDescription

    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Tile(
            label = stringResource(R.string.insights_stat_series),
            value = "${insights.totalSeries}",
            description = seriesDescription,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        Tile(
            label = stringResource(R.string.insights_stat_movies),
            value = "${insights.totalMovies}",
            description = moviesDescription,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        Tile(
            label = stringResource(R.string.insights_stat_avg_rating),
            value = ratingValue,
            description = ratingDescription,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun Tile(
    label: String,
    value: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    SerieeSurface(
        modifier = modifier.clearAndSetSemantics { contentDescription = "$label: $description" }
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                value,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.text,
                maxLines = 1
            )
            Text(
                label.let { if (p.isNeoBrutalist) it.uppercase() else it },
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 10.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 13.sp
            )
        }
    }
}

@Composable
private fun StatusCard(insights: Insights) {
    val p = LocalPalette.current
    val total = insights.statusCounts.values.sum()

    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(stringResource(R.string.insights_status_title))

            val barShape = RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 50.dp)
            if (p.isNeoBrutalist) {
                val activeSegments = insights.statusCounts.entries.filter { it.value > 0 }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = 2.dp, bottom = 2.dp)
                        .height(16.dp)
                        .drawBehind {
                            val shadowPx = 2.dp.toPx()
                            val radiusPx = 6.dp.toPx()
                            drawRoundRect(
                                color = p.border,
                                topLeft = Offset(shadowPx, shadowPx),
                                size = size,
                                cornerRadius = CornerRadius(radiusPx, radiusPx)
                            )
                        }
                        .clip(barShape)
                        .background(p.chip)
                        .border(2.5.dp, p.border, barShape)
                ) {
                    if (total > 0) {
                        activeSegments.forEachIndexed { idx, (status, count) ->
                            Box(
                                Modifier
                                    .weight(count.toFloat())
                                    .fillMaxHeight()
                                    .background(statusColor(status))
                            )
                            if (idx < activeSegments.lastIndex) {
                                Box(
                                    Modifier
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .background(p.border)
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(barShape)
                        .background(p.chip)
                ) {
                    if (total > 0) {
                        insights.statusCounts.forEach { (status, count) ->
                            if (count > 0) {
                                Box(
                                    Modifier
                                        .weight(count.toFloat())
                                        .fillMaxHeight()
                                        .background(statusColor(status))
                                )
                            }
                        }
                    }
                }
            }

            insights.statusCounts.forEach { (status, count) ->
                val percent = if (total == 0) 0 else count * 100 / total
                val rowDescription = stringResource(
                    R.string.insights_status_row,
                    stringResource(status.labelRes),
                    count,
                    percent
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = rowDescription },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dotShape = if (p.isNeoBrutalist) RoundedCornerShape(3.dp) else CircleShape
                    Box(
                        Modifier
                            .size(if (p.isNeoBrutalist) 11.dp else 8.dp)
                            .clip(dotShape)
                            .background(statusColor(status).copy(alpha = if (count == 0) 0.35f else 1f))
                            .then(
                                if (p.isNeoBrutalist) Modifier.border(1.5.dp, NeoBrutalistColors.Black, dotShape)
                                else Modifier
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(status.labelRes),
                        fontSize = 12.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.text,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$count",
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "$percent%",
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 11.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.muted,
                        modifier = Modifier.width(36.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RatingsCard(insights: Insights) {
    val p = LocalPalette.current
    val maxCount = (1..5).maxOfOrNull { insights.ratingCounts[it] } ?: 0

    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.insights_ratings_title))
            for (rating in 5 downTo 1) {
                val count = insights.ratingCounts.getOrElse(rating) { 0 }
                val fraction = if (maxCount == 0) 0f else count.toFloat() / maxCount
                val rowDescription = stringResource(R.string.insights_rating_row, rating, count)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = rowDescription },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        tint = if (p.isNeoBrutalist) p.text else p.starForeground,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        "$rating",
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    GradientProgressBar(
                        fraction = fraction,
                        modifier = Modifier.weight(1f),
                        colors = if (p.isNeoBrutalist) listOf(p.star) else listOf(p.primary, p.accent),
                        track = p.chip,
                        height = if (p.isNeoBrutalist) 12.dp else 6.dp
                    )
                    Text(
                        "$count",
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 11.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.muted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(32.dp)
                    )
                }
            }
        }
    }
}

/**
 * Vetro P3b: advanced insights — finished vs dropped per genre, the last
 * 90 days against all time, and episodes per month for the last 6 months.
 */
@Composable
private fun AdvancedInsightsCard(insights: Insights) {
    val p = LocalPalette.current
    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(stringResource(R.string.insights_advanced_title))

            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.insights_last_90_days),
                        fontSize = 12.sp,
                        color = p.muted
                    )
                    Text(
                        "${insights.episodesLast90Days} ${stringResource(R.string.insights_episodes_unit)}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.insights_all_time),
                        fontSize = 12.sp,
                        color = p.muted
                    )
                    Text(
                        "${insights.episodesAllTime} ${stringResource(R.string.insights_episodes_unit)}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                }
            }

            if (insights.genreOutcomes.isNotEmpty()) {
                Text(
                    stringResource(R.string.insights_genre_outcomes),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.text
                )
                insights.genreOutcomes.forEach { outcome ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            outcome.genre,
                            fontSize = 12.sp,
                            color = p.text,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Text(
                            "${outcome.finished} ${stringResource(R.string.insights_finished_short)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.successForeground
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "${outcome.dropped} ${stringResource(R.string.insights_dropped_short)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.dangerForeground
                        )
                    }
                }
            }

            if (insights.monthlyCounts.any { it.second > 0 }) {
                Text(
                    stringResource(R.string.insights_monthly_title),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.text
                )
                val maxMonth = insights.monthlyCounts.maxOf { it.second }.coerceAtLeast(1)
                insights.monthlyCounts.forEach { (month, count) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            month,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = p.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(min = 64.dp, max = 96.dp)
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(p.chip)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(count.toFloat() / maxMonth)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(p.primary)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("$count", fontSize = 12.sp, color = p.text)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsCard(insights: Insights) {
    val p = LocalPalette.current

    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(stringResource(R.string.insights_tags_title))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                insights.topTags.forEachIndexed { idx, (tag, count) ->
                    if (p.isNeoBrutalist) {
                        val chipFill = when (idx % 3) {
                            0 -> NeoBrutalistColors.SkyBlue
                            1 -> NeoBrutalistColors.Yellow
                            else -> NeoBrutalistColors.Pink
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(chipFill)
                                .border(2.dp, NeoBrutalistColors.Black, RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                stringResource(R.string.insights_tag_chip, tag, count),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoBrutalistColors.Black
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(
                                    if (p.isGlass) {
                                        if (p.isLight) Color.White.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.12f)
                                    } else p.chip
                                )
                                .border(
                                    width = if (p.isGlass) 0.75.dp else 1.dp,
                                    color = if (p.isGlass) Color.White.copy(alpha = if (p.isLight) 0.7f else 0.22f) else p.border,
                                    shape = CircleShape
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                stringResource(R.string.insights_tag_chip, tag, count),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.text
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityCard(insights: Insights) {
    val p = LocalPalette.current
    val configuration = LocalConfiguration.current
    val locale = configuration.primaryLocale()
    // Ticking-clock today: rolls over at midnight / follows timezone
    // changes instead of freezing at first composition (issue #188).
    val today = rememberToday()
    val gridStart = remember(today) {
        val thisMonday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        thisMonday.minusWeeks(11)
    }
    val weeks = remember(gridStart) {
        (0 until 12).map { week ->
            (0 until 7).map { day -> gridStart.plusDays(week * 7L + day) }
        }
    }
    val totalInWindow = insights.dailyCounts.values.sum()
    val activityTotal = pluralStringResource(
        R.plurals.insights_episode_count,
        totalInWindow,
        totalInWindow
    )

    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(
                title = stringResource(R.string.insights_activity_title),
                subtitle = stringResource(R.string.insights_activity_subtitle)
            )

            // One summary node for TalkBack instead of 84 individually
            // described cells (#200); the grid itself is decorative once
            // the total is announced.
            val heatmapSummary = stringResource(R.string.insights_activity_title) +
                ", " + stringResource(R.string.insights_activity_subtitle) +
                ". " + activityTotal
            // Cap the heatmap labels' effective size past font scale
            // 1.3, like the nav/segmented labels (#386): the cell width
            // comes from maxWidth only, so at font scale 2.0 (worse
            // with 125% display size shrinking the dp width) uncapped
            // 9.sp month/day labels overflowed their fixed boxes and
            // overlapped neighbouring labels and cells. At normal
            // scale the size is unchanged.
            val heatLabelSize =
                (9f * cappedLabelScale(LocalDensity.current.fontScale)).sp
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = heatmapSummary }
            ) {
                val cell = ((maxWidth - 55.dp) / 12f).coerceIn(10.dp, 22.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        Modifier.padding(start = 22.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        weeks.forEachIndexed { index, week ->
                            val monday = week.first()
                            val previous = weeks.getOrNull(index - 1)?.first()
                            // Fixed label height; the text may overflow the
                            // cell width visibly instead of clipping (#200)
                            // — the boxes to its right are empty until the
                            // next month, and the capped size above keeps
                            // it from reaching that label.
                            Box(Modifier.width(cell).height(14.dp)) {
                                if (previous == null || previous.month != monday.month) {
                                    Text(
                                        monday.month.getDisplayName(TextStyle.SHORT, locale),
                                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                        fontSize = heatLabelSize,
                                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                        color = p.muted,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Visible
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            (0 until 7).forEach { day ->
                                Box(
                                    Modifier
                                        .width(19.dp)
                                        .height(cell),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        gridStart.plusDays(day.toLong()).dayOfWeek
                                            .getDisplayName(TextStyle.NARROW, locale),
                                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                        fontSize = heatLabelSize,
                                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                        color = p.muted,
                                        maxLines = 1,
                                        softWrap = false,
                                        // Ellipsize inside the fixed 19.dp
                                        // gutter instead of spilling into
                                        // the cells at extreme scales.
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            (0 until 7).forEach { day ->
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    weeks.forEach { week ->
                                        val date = week[day]
                                        val count = insights.dailyCounts[date] ?: 0
                                        HeatCell(
                                            count = count,
                                            isToday = date == today,
                                            size = cell
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Text(
                activityTotal,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 11.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.muted
            )
            Text(
                stringResource(R.string.insights_activity_note),
                fontSize = 10.sp,
                color = p.muted
            )
        }
    }
}

@Composable
private fun HeatCell(
    count: Int,
    isToday: Boolean,
    size: Dp
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        val fill = when {
            count <= 0 -> p.chip
            count == 1 -> NeoBrutalistColors.SkyBlue
            count <= 3 -> NeoBrutalistColors.Mint
            else -> NeoBrutalistColors.Yellow
        }
        val shape = RoundedCornerShape(3.dp)
        Box(
            Modifier
                .size(size)
                .clip(shape)
                .background(fill)
                .border(
                    width = if (isToday) 2.dp else 1.dp,
                    color = p.border,
                    shape = shape
                )
        )
        return
    }
    val alpha = when {
        count <= 0 -> 0f
        count == 1 -> 0.24f
        count <= 3 -> 0.45f
        count <= 6 -> 0.68f
        else -> 1f
    }
    val shape = RoundedCornerShape(3.dp)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(if (count <= 0) p.chip else p.primary.copy(alpha = alpha))
            .then(if (isToday) Modifier.border(1.dp, p.primaryForeground, shape) else Modifier)
    )
}

@Composable
private fun RecentActivityCard(
    insights: Insights,
    items: List<MediaItem>,
    totalEvents: Int,
    onOpen: (MediaItem) -> Unit,
    onClear: () -> Unit,
    onSeeAll: () -> Unit
) {
    val p = LocalPalette.current
    val byId = remember(items) { items.associateBy { it.id } }
    // One clock for the whole card; rows used to each run their own
    // minute ticker.
    val now = rememberNow()
    val recentCount = insights.recent.size

    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(
                title = stringResource(R.string.insights_recent_title),
                subtitle = if (recentCount > 0) {
                    pluralStringResource(R.plurals.insights_recent_count, recentCount, recentCount)
                } else null,
                trailing = if (recentCount > 0) {
                    {
                        if (p.isNeoBrutalist) {
                            NeoBrutalistBox(
                                onClick = onClear,
                                role = Role.Button,
                                backgroundColor = NeoBrutalistColors.CoralRed,
                                borderColor = p.border,
                                shadowColor = NeoBrutalistColors.Black,
                                borderWidth = 2.dp,
                                shadowOffset = 2.dp,
                                cornerRadius = 6.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    stringResource(R.string.insights_clear_history),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoBrutalistColors.Black
                                )
                            }
                        } else {
                            Box(
                                Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(SerieeShape.pill)
                                    .background(if (p.isGlass) p.chip.copy(alpha = 0.55f) else p.chip)
                                    .clickable(role = Role.Button, onClick = onClear)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    stringResource(R.string.insights_clear_history),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.dangerForeground
                                )
                            }
                        }
                    }
                } else null
            )

            if (insights.recent.isEmpty()) {
                Text(
                    stringResource(R.string.insights_recent_empty),
                    fontSize = 12.sp,
                    color = p.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp)
                )
            } else {
                insights.recent.forEach { event ->
                    WatchEventRow(
                        event = event,
                        item = byId[event.itemId],
                        onOpen = onOpen,
                        now = now
                    )
                }
                if (totalEvents > recentCount) {
                    TextButton(
                        onClick = onSeeAll,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            stringResource(R.string.insights_history_see_all),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.primaryForeground
                        )
                    }
                }
            }
        }
    }
}
