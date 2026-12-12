package com.seriee.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchHistoryRules
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * One watch-history row: poster, current title when the item still exists
 * (the event's snapshot title otherwise), episode meta and relative time.
 * Shared by the Insights recent-activity card and the full history view.
 */
@Composable
internal fun WatchEventRow(
    event: WatchEvent,
    item: MediaItem?,
    onOpen: (MediaItem) -> Unit,
    // Hoisted by the caller: one minute ticker per screen/card, not one
    // coroutine + lifecycle observer per row. Relative labels still
    // re-derive on the tick (and on resume) so "5m ago" does not stay
    // frozen on a history left open across the hour.
    now: Long,
    standalone: Boolean = false
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val relative = remember(event.watchedAt, now / 60_000L) {
        relativeTime(context, event.watchedAt, now)
    }
    val meta = when {
        event.count > 1 -> pluralStringResource(
            R.plurals.insights_episode_count,
            event.count,
            event.count
        )
        event.type == MediaType.Movie -> stringResource(R.string.movie_watched)
        else -> stringResource(
            R.string.insights_event_season_episode,
            event.season,
            event.episode
        )
    }
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(
                    // Deleted titles are not one merged, non-clickable
                    // TalkBack stop; their texts read separately (#371).
                    if (item != null) Modifier.semantics(mergeDescendants = true) {}
                    else Modifier
                ),
            onClick = if (item != null) ({ onOpen(item) }) else null,
            role = if (item != null) Role.Button else null,
            backgroundColor = p.chip,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
            cornerRadius = 6.dp,
            contentPadding = PaddingValues(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Poster(
                    url = item?.poster ?: "",
                    modifier = Modifier.size(width = 40.dp, height = 54.dp),
                    shape = RoundedCornerShape(6.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item?.title ?: event.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        meta,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    Text(
                        relative,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = p.muted
                    )
                }
            }
        }
    } else {
        // Standalone rows (full history view) sit directly on the theme
        // backdrop, so they get a real themed surface — Cyber panel,
        // glass, or card — instead of floating borderless on it
        // (issue #188). Inside the Insights card the card itself is the
        // surface and rows stay flat.
        val row: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (!standalone && p.isGlass) p.chip.copy(alpha = 0.45f)
                        else Color.Transparent
                    )
                    .then(
                        if (item != null) {
                            Modifier.clickable(role = Role.Button) { onOpen(item) }
                        } else Modifier
                    )
                    .padding(8.dp)
                    .then(
                        if (item != null) Modifier.semantics(mergeDescendants = true) {}
                        else Modifier
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Poster(
                    url = item?.poster ?: "",
                    modifier = Modifier.size(width = 40.dp, height = 54.dp),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item?.title ?: event.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(meta, fontSize = 11.sp, color = p.primaryForeground)
                    Text(relative, fontSize = 10.sp, color = p.muted)
                }
            }
        }
        if (standalone) {
            SerieeSurface(Modifier.fillMaxWidth()) { row() }
        } else {
            row()
        }
    }
}

/**
 * The full watch history (issue #117): every stored event — up to
 * [WatchHistoryRules.MAX_EVENTS] over [WatchHistoryRules.RETENTION_DAYS]
 * days — grouped by local day in a lazy list. Opened from the Insights
 * recent-activity card's "See all" entry; clearing reuses the Insights
 * confirmation via [onClearRequest].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WatchHistoryView(
    history: List<WatchEvent>,
    // Hoisted by Insights so the position survives back/forward as well
    // as rotation (the holder itself is saveable) — issue #187.
    listState: LazyListState = rememberLazyListState(),
    items: List<MediaItem>,
    padding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (MediaItem) -> Unit,
    onClearRequest: () -> Unit
) {
    val p = LocalPalette.current
    // Follow the shared ticking clock (zone re-read on every tick/resume)
    // so Today/Yesterday labels and day grouping roll over at midnight
    // and follow timezone changes instead of freezing at first
    // composition — same approach as Calendar (issues #106, #188).
    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    val groups = remember(history, zone) { WatchHistoryRules.groupByDay(history, zone) }
    val byId = remember(items) { items.associateBy { it.id } }
    val today = remember(now, zone) { todayAt(now, zone) }
    val locale = LocalConfiguration.current.primaryLocale()
    val dayFormatter = remember(locale) {
        DateTimeFormatter.ofPattern("EEE, d MMM yyyy", locale)
    }

    // No opaque background: the theme backdrop (gradient, image,
    // Cyber grid, Liquid) shows through like on Insights (issue #188).
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 8.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = 4.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = p.text
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.insights_history_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.text
                )
                Text(
                    // Count what is actually shown: groupByDay drops
                    // absurd/future-dated events (issue #371).
                    pluralStringResource(
                        R.plurals.insights_history_count,
                        groups.sumOf { it.events.size },
                        groups.sumOf { it.events.size }
                    ),
                    fontSize = 12.sp,
                    color = p.muted
                )
            }
            if (history.isNotEmpty()) {
                TextButton(onClick = onClearRequest) {
                    Text(
                        stringResource(R.string.insights_clear_history),
                        fontSize = 13.sp,
                        color = p.dangerForeground
                    )
                }
            }
        }

        if (groups.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.History,
                title = stringResource(R.string.insights_history_title),
                hint = stringResource(R.string.insights_recent_empty),
                modifier = Modifier.padding(top = 40.dp)
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                groups.forEach { group ->
                    stickyHeader(key = "history-day-${group.date}", contentType = "day") {
                        // Floating themed pill (like the Progress sticky
                        // controls) instead of a full-width opaque band,
                        // so the backdrop stays visible around it while
                        // rows still slide cleanly underneath.
                        Box(
                            Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(50),
                                    tint = p.surface,
                                    lens = true
                                )
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = when (group.date) {
                                    today -> stringResource(R.string.insights_history_today)
                                    today.minusDays(1) -> stringResource(R.string.time_yesterday)
                                    else -> dayFormatter.format(group.date)
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.muted
                            )
                        }
                    }
                    items(
                        group.events,
                        key = { event ->
                            "history-${event.itemId}-${event.season}-${event.episode}-${event.watchedAt}"
                        },
                        contentType = { "event" }
                    ) { event ->
                        WatchEventRow(
                            event = event,
                            item = byId[event.itemId],
                            onOpen = onOpen,
                            now = now,
                            standalone = true
                        )
                    }
                }
            }
        }
    }
}
