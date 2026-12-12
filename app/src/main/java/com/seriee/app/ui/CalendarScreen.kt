package com.seriee.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * F4: Weekly airing calendar. Groups every title with a known next-airing
 * time (plus Coming Soon releases) by local calendar day, from today
 * onward, soonest first.
 */
@Composable
fun CalendarScreen(
    list: List<MediaItem>,
    padding: PaddingValues,
    onOpen: (MediaItem) -> Unit,
    onAdd: () -> Unit = {},
    onDiscover: () -> Unit = {}
) {
    val p = LocalPalette.current
    // Follow the shared ticking clock (which also re-reads on resume) so
    // "today" rolls over at midnight and follows timezone changes, instead
    // of freezing on whatever day the screen was first composed (issue #106).
    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    val state = remember(list, now, zone) { calendarState(list, now, zone) }
    val today = state.today
    val grouped = state.grouped
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale.getDefault()) }
    // Follow the device 12/24-hour preference instead of hardcoding
    // 24-hour times for 12-hour users (issue #288).
    val context = androidx.compose.ui.platform.LocalContext.current
    val timeFmt = remember(context) {
        val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
    }

    LazyColumn(
        // Saveable holder: scroll survives rotation/pager disposal (#187).
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            Text(
                stringResource(R.string.calendar_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = p.text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (grouped.isEmpty()) {
            item {
                // Empty calendar used to be a dead end (#362): offer the two
                // ways to get a schedule - add a title, or find one in
                // Discover.
                EmptyState(
                    icon = Icons.Filled.CalendarMonth,
                    title = stringResource(R.string.calendar_empty_title),
                    hint = stringResource(R.string.calendar_empty),
                    ctaLabel = stringResource(R.string.add),
                    onCta = onAdd,
                    secondaryCtaLabel = stringResource(R.string.nav_discover),
                    onSecondaryCta = onDiscover,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
        }
        grouped.forEach { (date, dayEntries) ->
            item(key = "day-$date", contentType = "day") {
                val label = when (date) {
                    today -> stringResource(R.string.calendar_today, date.format(dayFmt))
                    today.plusDays(1) -> stringResource(R.string.calendar_tomorrow, date.format(dayFmt))
                    else -> date.format(dayFmt)
                }
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = p.text,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
                )
            }
            items(dayEntries, key = { "cal-${it.item.id}-${it.at}" }, contentType = { "entry" }) { (_, at, item) ->
                Row(
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = null,
                            placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                            fadeOutSpec = null
                        )
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onOpen(item) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Poster(item.poster, Modifier.size(width = 42.dp, height = 62.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = p.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val epLabel = if (item.nextEpisode != null) {
                            stringResource(R.string.calendar_episode_label, item.nextEpisode) +
                                (item.nextEpisodeSeason?.let { season ->
                                    " " + stringResource(R.string.calendar_season_suffix, season)
                                } ?: "")
                        } else {
                            stringResource(R.string.calendar_released)
                        }
                        Text(
                            "$epLabel • ${Instant.ofEpochMilli(at).atZone(zone).format(timeFmt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = p.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

/** Everything [CalendarScreen] renders for one clock reading. */
internal data class CalendarState(
    val today: LocalDate,
    val grouped: Map<LocalDate, List<CalendarEntry>>
)

/**
 * Derives the calendar's render state from a single clock reading: [today]
 * is the local date of [nowMillis] in [zone], and the grouped entries keep
 * only days from that today onward. Keeping the whole derivation in this
 * one pure (list, now, zone) function is what lets tests prove "today"
 * follows the ticking clock and the current zone instead of freezing at
 * first composition (issue #106).
 */
internal fun calendarState(
    list: List<MediaItem>,
    nowMillis: Long,
    zone: ZoneId
): CalendarState {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    return CalendarState(today, groupCalendarEntries(list, zone, today))
}

/** One calendar row: the local day it falls on, its exact instant, and the item. */
internal data class CalendarEntry(val date: LocalDate, val at: Long, val item: MediaItem)

/**
 * Groups upcoming airings and releases by local day, soonest first. Days
 * before [today] are dropped — the calendar only looks forward, so elapsed
 * releases do not pile up in the tab forever (issue #105).
 */
internal fun groupCalendarEntries(
    list: List<MediaItem>,
    zone: ZoneId,
    today: LocalDate
): Map<LocalDate, List<CalendarEntry>> {
    val entries = list.mapNotNull { item ->
        // Earliest upcoming of the two known dates: a stale past
        // nextAirAt must not hide a future releaseDate (issue #288).
        val at = listOfNotNull(item.nextAirAt, item.releaseDate)
            .filter { !Instant.ofEpochMilli(it).atZone(zone).toLocalDate().isBefore(today) }
            .minOrNull() ?: return@mapNotNull null
        val date = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        CalendarEntry(date, at, item)
    }
        .sortedWith(compareBy({ it.date }, { it.at }))
    return entries.groupBy { it.date }
}
