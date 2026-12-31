package com.seriee.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchStatus
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Calendar presentation: scrolling agenda or month grid. */
internal enum class CalendarViewMode { Agenda, Month }

/** Calendar entry filter. */
internal enum class CalendarFilter { All, Watching, PremiereFinale }

/** True for a premiere (release / episode 1) or a season finale entry. */
internal fun CalendarEntry.isPremiereOrFinale(): Boolean {
    if (isRelease || item.nextEpisode == 1) return true
    val next = item.nextEpisode ?: return false
    val seasonTotal = item.effectiveSeasons
        .firstOrNull { it.number == (item.nextEpisodeSeason ?: item.season) }
        ?.totalEp ?: item.totalEp
    return seasonTotal > 1 && next >= seasonTotal
}

/** Aired-but-unwatched episodes behind this entry (catch-up mark). */
internal fun CalendarEntry.catchUpCount(): Int {
    val aired = item.lastAiredEpisode ?: item.nextEpisode?.minus(1) ?: return 0
    val watched = item.effectiveSeasons
        .firstOrNull { it.number == (item.lastAiredEpisodeSeason ?: item.nextEpisodeSeason ?: item.season) }
        ?.currentEp ?: item.currentEp
    return (aired - watched).coerceAtLeast(0)
}

internal fun filterCalendarEntries(
    entries: List<CalendarEntry>,
    filter: CalendarFilter
): List<CalendarEntry> = when (filter) {
    CalendarFilter.All -> entries
    CalendarFilter.Watching -> entries.filter { it.item.status == WatchStatus.Watching }
    CalendarFilter.PremiereFinale -> entries.filter { it.isPremiereOrFinale() }
}

/** Locale-first-day month grid dates covering [month] in whole weeks. */
internal fun monthGridDates(
    month: YearMonth,
    firstDay: DayOfWeek = java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek,
): List<LocalDate> {
    val first = month.atDay(1)
    val offset = (first.dayOfWeek.value - firstDay.value + 7) % 7
    val start = first.minusDays(offset.toLong())
    val cells = if (offset + month.lengthOfMonth() > 35) 42 else 35
    return (0 until cells).map { start.plusDays(it.toLong()) }
}

/** Countdown parts (days, hours, minutes) until [at] from [now]. */
internal fun countdownParts(now: Long, at: Long): Triple<Long, Long, Long> {
    val minutes = ((at - now).coerceAtLeast(0L) + 59_999L) / 60_000L
    return Triple(minutes / (24 * 60), (minutes / 60) % 24, minutes % 60)
}

/**
 * The hero entry: the first entry still in the future. Entries that
 * already aired today stay in the agenda but must not pose as "Next
 * up" with a clamped 0-minute countdown (hunt7 D5), so there is no
 * fallback to the first entry when everything is in the past.
 */
internal fun nextCalendarEntry(entries: List<CalendarEntry>, now: Long): CalendarEntry? =
    entries.firstOrNull { it.at >= now }

/**
 * Fixed LazyColumn items before the day sections: header, controls,
 * the loading row while a grouping pass runs, the hero when present,
 * and the week strip. The week-strip jump index must count the
 * loading row too, or a tap during loading lands one section early
 * (hunt7 D4).
 */
internal fun calendarFixedItemCount(hasHero: Boolean, loading: Boolean): Int =
    2 + (if (loading) 1 else 0) + (if (hasHero) 1 else 0) + 1

/**
 * True when a saved Calendar selection belongs to an earlier day
 * than [today] (midnight rollover, process death overnight, timezone
 * change) and must reset to today instead of opening on a stale
 * date/month (hunt7 D6). An unparseable anchor counts as stale.
 */
internal fun calendarSelectionStale(anchorText: String, today: LocalDate): Boolean =
    runCatching { LocalDate.parse(anchorText) }.getOrNull() != today

/** Tile shape following the active theme, like Settings tiles. */
private fun calendarTileShape(p: SeriePalette): Shape = when {
    p.isMetro -> RoundedCornerShape(0.dp)
    p.isCyber -> CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp)
    p.isNeoBrutalist -> RoundedCornerShape(8.dp)
    p.isGlass -> RoundedCornerShape(24.dp)
    else -> RoundedCornerShape(18.dp)
}

@Composable
private fun Modifier.calendarTileSurface(p: SeriePalette, shape: Shape): Modifier = this.then(
    when {
        p.isMetro -> Modifier.clip(shape).background(p.card)
        p.isCyber || p.isNeoBrutalist || p.isGlass -> Modifier.liquidGlass(shape = shape)
        else -> Modifier.clip(shape).background(p.card).border(1.dp, p.border, shape)
    }
)

/**
 * Airing calendar (redesign 2026-12-20): hero next-episode countdown,
 * week strip with dots (tap jumps the agenda), episode cards with
 * poster/time/season/countdown/reminder bell and catch-up marks, an
 * Agenda/Month toggle with a mini-poster month grid, and
 * All/Watching/Premiere-finale filters. Shapes follow the theme and
 * the custom background shows through like everywhere else.
 */
@Composable
fun CalendarScreen(
    list: List<MediaItem>,
    padding: PaddingValues,
    onOpen: (MediaItem) -> Unit,
    onAdd: () -> Unit = {},
    onDiscover: () -> Unit = {},
    scheduleRefetchState: com.seriee.app.data.ScheduleRefetchState =
        com.seriee.app.data.ScheduleRefetchState(),
    comingSoonPeriodicCheck: Boolean = false,
    onToggleComingSoonPeriodic: (Boolean) -> Unit = {},
    onRefetchComingSoon: () -> Unit = {},
    onCancelScheduleRefetch: () -> Unit = {},
    onConfirmScheduleProposal: (String) -> Unit = {},
    onDismissScheduleProposal: (String) -> Unit = {},
    onClearScheduleRefetchResults: () -> Unit = {}
) {
    val p = LocalPalette.current
    val calendarLoadingText = stringResource(R.string.calendar_loading)
    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    // Grouping + export candidates are a full-library scan: run them
    // on a background dispatcher, cached per (library snapshot, day).
    // Keying on the day — not the minute tick — means the 60 s clock
    // only refreshes countdowns, never re-groups the library. The
    // previous result stays visible while a pass runs; until the
    // first pass lands a loading row shows instead of an empty claim.
    val today = remember(now, zone) {
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    }
    val (calendarComputed, calendarPending) = rememberBackgroundComputed(
        slot = "calendar",
        keyParts = listOf(list, today, zone.id)
    ) {
        calendarState(list, today.atStartOfDay(zone).toInstant().toEpochMilli(), zone) to
            upcomingCalendarEvents(list, today.atStartOfDay(zone).toInstant().toEpochMilli(), zone)
    }
    val state = calendarComputed?.first ?: CalendarState(today, emptyMap())
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale.getDefault()) }
    val context = LocalContext.current
    val timeFmt = remember(context) {
        val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
    }

    var viewModeName by rememberSaveable { mutableStateOf(CalendarViewMode.Agenda.name) }
    val viewMode = CalendarViewMode.entries.firstOrNull { it.name == viewModeName }
        ?: CalendarViewMode.Agenda
    var filterName by rememberSaveable { mutableStateOf(CalendarFilter.All.name) }
    val filter = CalendarFilter.entries.firstOrNull { it.name == filterName }
        ?: CalendarFilter.All
    var selectedDateText by rememberSaveable { mutableStateOf(today.toString()) }
    val selectedDate = remember(selectedDateText, today) {
        runCatching { LocalDate.parse(selectedDateText) }.getOrDefault(today)
    }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    val month = remember(monthText, today) {
        runCatching { YearMonth.parse(monthText) }.getOrDefault(YearMonth.from(today))
    }
    // Day the selection was made on. Restoring after midnight (or
    // living across it) resets selection + month to the new today;
    // a same-day restore keeps the user's picked date (hunt7 D6).
    var selectionAnchorText by rememberSaveable { mutableStateOf(today.toString()) }
    LaunchedEffect(today) {
        if (calendarSelectionStale(selectionAnchorText, today)) {
            selectedDateText = today.toString()
            monthText = YearMonth.from(today).toString()
            selectionAnchorText = today.toString()
        }
    }

    val allEntries = remember(state) { state.grouped.values.flatten() }
    val entries = remember(allEntries, filter) { filterCalendarEntries(allEntries, filter) }
    val grouped = remember(entries) { entries.groupBy { it.date } }
    val nextEntry = remember(entries, now) { nextCalendarEntry(entries, now) }
    val entriesByDate = grouped

    // Computed from start-of-day (the cache key); the exact-now cut is
    // a cheap filter over the candidates, not another library scan.
    val exportCandidates = remember(calendarComputed, now) {
        calendarComputed?.second.orEmpty().filter { it.at >= now }
    }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var exportSession by rememberSaveable { mutableIntStateOf(0) }
    if (showExport) {
        CalendarExportDialog(
            candidates = exportCandidates,
            zone = zone,
            session = exportSession,
            onDismiss = { showExport = false }
        )
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Fixed items before the day sections: header, controls, loading
    // row (while grouping), hero, week strip (agenda) — the jump
    // index must match the layout below, loading row included.
    val comingSoonItems = remember(list) {
        com.seriee.app.data.ReleaseSchedules.comingSoon(list)
    }
    val fixedItems = calendarFixedItemCount(
        hasHero = nextEntry != null,
        loading = calendarPending
    ) + if (comingSoonItems.isNotEmpty()) 1 else 0
    fun jumpToDate(date: LocalDate) {
        selectedDateText = date.toString()
        selectionAnchorText = today.toString()
        val target = grouped.keys.firstOrNull { !it.isBefore(date) } ?: return
        var index = fixedItems
        for ((day, dayEntries) in grouped) {
            if (day == target) break
            index += 1 + dayEntries.size
        }
        scope.launch { listState.animateScrollToItem(index) }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.calendar_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    modifier = Modifier.weight(1f)
                )
                if (exportCandidates.isNotEmpty()) {
                    TextButton(onClick = { exportSession++; showExport = true }) {
                        Icon(
                            imageVector = Icons.Filled.IosShare,
                            contentDescription = null,
                            tint = p.primaryForeground,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.calendar_export_button),
                            color = p.primaryForeground,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        item(key = "controls") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalendarChip(
                        label = stringResource(R.string.calendar_view_agenda),
                        selected = viewMode == CalendarViewMode.Agenda
                    ) { viewModeName = CalendarViewMode.Agenda.name }
                    CalendarChip(
                        label = stringResource(R.string.calendar_view_month),
                        selected = viewMode == CalendarViewMode.Month
                    ) { viewModeName = CalendarViewMode.Month.name }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalendarChip(
                        label = stringResource(R.string.calendar_filter_all),
                        selected = filter == CalendarFilter.All
                    ) { filterName = CalendarFilter.All.name }
                    CalendarChip(
                        label = stringResource(R.string.status_watching),
                        selected = filter == CalendarFilter.Watching
                    ) { filterName = CalendarFilter.Watching.name }
                    CalendarChip(
                        label = stringResource(R.string.calendar_filter_premiere_finale),
                        selected = filter == CalendarFilter.PremiereFinale
                    ) { filterName = CalendarFilter.PremiereFinale.name }
                }
            }
        }
        if (comingSoonItems.isNotEmpty()) {
            item(key = "coming-soon") {
                ComingSoonSection(
                    items = comingSoonItems,
                    refetchState = scheduleRefetchState,
                    periodicCheck = comingSoonPeriodicCheck,
                    onTogglePeriodic = onToggleComingSoonPeriodic,
                    onRefetch = onRefetchComingSoon,
                    onCancelRefetch = onCancelScheduleRefetch,
                    onConfirmProposal = onConfirmScheduleProposal,
                    onDismissProposal = onDismissScheduleProposal,
                    onClearResults = onClearScheduleRefetchResults,
                    onOpen = onOpen
                )
            }
        }
        if (calendarPending) {
            item(key = "calendar-loading") {
                SerieeLoadingRow(
                    text = calendarLoadingText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
        if (nextEntry != null) {
            item(key = "hero") {
                CalendarHero(nextEntry, now, zone, timeFmt) { onOpen(nextEntry.item) }
            }
        }
        if (viewMode == CalendarViewMode.Agenda) {
            item(key = "week-strip") {
                WeekStrip(
                    today = today,
                    selected = selectedDate,
                    entriesByDate = entriesByDate,
                    onSelect = { jumpToDate(it) }
                )
            }
            if (grouped.isEmpty() && !calendarPending) {
                item(key = "empty") {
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
                        today.plusDays(1) ->
                            stringResource(R.string.calendar_tomorrow, date.format(dayFmt))
                        else -> date.format(dayFmt)
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text,
                        modifier = Modifier.padding(
                            start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp
                        )
                    )
                }
                items(
                    dayEntries,
                    key = { "cal-${it.item.id}-${it.at}" },
                    contentType = { "entry" }
                ) { entry ->
                    EpisodeCard(entry, now, zone, timeFmt) { onOpen(entry.item) }
                }
            }
        } else {
            item(key = "month") {
                MonthGrid(
                    month = month,
                    today = today,
                    selected = selectedDate,
                    entriesByDate = entriesByDate,
                    onMonthChange = { newMonth ->
                        // Selection moves with the month and never
                        // goes before the current month (M13).
                        val clamped = maxOf(newMonth, YearMonth.from(today))
                        monthText = clamped.toString()
                        selectedDateText = calendarMonthSelection(
                            clamped, selectedDate, today
                        ).toString()
                        selectionAnchorText = today.toString()
                    },
                    onSelect = { date ->
                        selectedDateText = date.toString()
                        monthText = YearMonth.from(date).toString()
                        selectionAnchorText = today.toString()
                    }
                )
            }
            val dayEntries = entriesByDate[selectedDate].orEmpty()
            item(key = "month-day") {
                Text(
                    stringResource(
                        R.string.calendar_month_day,
                        selectedDate.format(dayFmt),
                        dayEntries.size
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = p.text,
                    modifier = Modifier.padding(
                        start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp
                    )
                )
            }
            if (dayEntries.isEmpty()) {
                item(key = "month-empty") {
                    Text(
                        stringResource(R.string.calendar_month_empty),
                        color = p.muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
            items(
                dayEntries,
                key = { "cal-month-${it.item.id}-${it.at}" },
                contentType = { "entry" }
            ) { entry ->
                EpisodeCard(entry, now, zone, timeFmt) { onOpen(entry.item) }
            }
        }
        item(key = "tail") { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun CalendarChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = calendarTileShape(p)
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { this.selected = selected }
            .themedSurface(shape, if (selected) p.accent else p.chip)
            .border(
                if (p.isNeoBrutalist) 2.dp else 1.dp,
                if (selected) p.accent else p.border,
                shape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) p.onAccent else p.text,
            maxLines = 1
        )
    }
}

@Composable
private fun countdownText(now: Long, at: Long): String {
    val (days, hours, minutes) = countdownParts(now, at)
    return when {
        days > 0 -> stringResource(R.string.calendar_countdown_days, days, hours)
        hours > 0 -> stringResource(R.string.calendar_countdown_hours, hours, minutes)
        else -> stringResource(R.string.calendar_countdown_minutes, minutes)
    }
}

@Composable
private fun episodeLabel(entry: CalendarEntry): String {
    val item = entry.item
    return when {
        entry.isRelease -> stringResource(R.string.calendar_released)
        item.nextEpisode != null ->
            stringResource(R.string.calendar_episode_label, item.nextEpisode) +
                (item.nextEpisodeSeason?.let { season ->
                    " " + stringResource(R.string.calendar_season_group, season)
                } ?: "")
        else -> stringResource(R.string.calendar_airing)
    }
}

@Composable
private fun CalendarHero(
    entry: CalendarEntry,
    now: Long,
    zone: ZoneId,
    timeFmt: DateTimeFormatter,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = calendarTileShape(p)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .calendarTileSurface(p, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Poster(entry.item.poster, Modifier.size(width = 56.dp, height = 82.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.calendar_next_up),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = if (p.isCyber) FontFamily.Monospace else FontFamily.Default,
                color = p.accentForeground
            )
            Text(
                entry.item.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = p.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${episodeLabel(entry)} • " +
                    Instant.ofEpochMilli(entry.at).atZone(zone).format(timeFmt),
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                countdownText(now, entry.at),
                fontWeight = FontWeight.ExtraBold,
                color = p.reminderForeground
            )
        }
        ReminderBell(entry.item.reminderEnabled)
    }
}

@Composable
private fun ReminderBell(enabled: Boolean) {
    val p = LocalPalette.current
    Icon(
        imageVector = if (enabled) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
        contentDescription = stringResource(
            if (enabled) R.string.calendar_reminder_on else R.string.calendar_reminder_off
        ),
        tint = if (enabled) p.accentForeground else p.muted,
        modifier = Modifier.size(22.dp)
    )
}

@Composable
private fun WeekStrip(
    today: LocalDate,
    selected: LocalDate,
    entriesByDate: Map<LocalDate, List<CalendarEntry>>,
    onSelect: (LocalDate) -> Unit
) {
    val p = LocalPalette.current
    val shape = calendarTileShape(p)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        (0L..6L).forEach { offset ->
            val date = today.plusDays(offset)
            val count = entriesByDate[date]?.size ?: 0
            val isSelected = date == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 64.dp)
                    .semantics {
                        this.selected = isSelected
                        contentDescription = date.toString()
                    }
                    .themedSurface(shape, if (isSelected) p.accent else p.chip)
                    .border(
                        if (p.isNeoBrutalist) 2.dp else 1.dp,
                        if (isSelected) p.accent else p.border,
                        shape
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton
                    ) { onSelect(date) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    date.dayOfWeek.getDisplayName(TextStyle.SHORT, LocalConfiguration.current.locales[0]),
                    fontSize = 11.sp,
                    color = if (isSelected) p.onAccent else p.muted,
                    maxLines = 1
                )
                Text(
                    date.dayOfMonth.toString(),
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) p.onAccent else p.text
                )
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(count.coerceAtMost(3)) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .themedSurface(RoundedCornerShape(3.dp), if (isSelected) p.onAccent else p.reminder)
                        )
                    }
                    if (count == 0) Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun EpisodeCard(
    entry: CalendarEntry,
    now: Long,
    zone: ZoneId,
    timeFmt: DateTimeFormatter,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = calendarTileShape(p)
    val catchUp = entry.catchUpCount()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .calendarTileSurface(p, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Poster(entry.item.poster, Modifier.size(width = 48.dp, height = 70.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = p.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${episodeLabel(entry)} • " +
                    Instant.ofEpochMilli(entry.at).atZone(zone).format(timeFmt) +
                    " • " + countdownText(now, entry.at),
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (entry.isPremiereOrFinale()) {
                    CalendarBadge(
                        stringResource(
                            if (entry.isRelease || entry.item.nextEpisode == 1) {
                                R.string.calendar_premiere
                            } else {
                                R.string.ongoing_finale
                            }
                        )
                    )
                }
                if (catchUp > 0) {
                    CalendarBadge(stringResource(R.string.calendar_catch_up, catchUp))
                }
            }
        }
        ReminderBell(entry.item.reminderEnabled)
    }
}

@Composable
private fun CalendarBadge(label: String) {
    val p = LocalPalette.current
    val shape = calendarTileShape(p)
    Box(
        Modifier
            .themedSurface(shape, p.accentSoft)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.accentForeground,
            maxLines = 1
        )
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    entriesByDate: Map<LocalDate, List<CalendarEntry>>,
    onMonthChange: (YearMonth) -> Unit,
    onSelect: (LocalDate) -> Unit
) {
    val p = LocalPalette.current
    val shape = calendarTileShape(p)
    val monthFmt = remember {
        DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onMonthChange(month.minusMonths(1)) },
                enabled = month > YearMonth.from(today),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.calendar_previous_month),
                    tint = if (month > YearMonth.from(today)) {
                        p.text
                    } else {
                        p.muted.copy(alpha = 0.35f)
                    }
                )
            }
            Text(
                month.atDay(1).format(monthFmt),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = p.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onMonthChange(month.plusMonths(1)) }) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.calendar_next_month),
                    tint = p.text
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val firstDay = java.time.temporal.WeekFields.of(
                LocalConfiguration.current.locales[0]
            ).firstDayOfWeek
            (0 until 7).map { firstDay.plus(it.toLong()) }.forEach { day ->
                Text(
                    day.getDisplayName(TextStyle.NARROW, LocalConfiguration.current.locales[0]),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        monthGridDates(month).chunked(7).forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                week.forEach { date ->
                    val dayEntries = entriesByDate[date].orEmpty()
                    val inMonth = YearMonth.from(date) == month
                    val isSelected = date == selected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            // Min height instead of a fixed aspect:
                            // day + poster + "+n" must not clip on
                            // narrow screens / large font (LOW).
                            .heightIn(min = 64.dp)
                            .semantics {
                                this.selected = isSelected
                                contentDescription = date.toString()
                            }
                            .clip(shape)
                            .background(
                                when {
                                    isSelected -> p.accent
                                    date == today -> p.accentSoft
                                    else -> p.chip
                                }
                            )
                            .border(
                                if (p.isNeoBrutalist) 2.dp else 1.dp,
                                if (isSelected) p.accent else p.border,
                                shape
                            )
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton
                            ) { onSelect(date) }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            date.dayOfMonth.toString(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                isSelected -> p.onAccent
                                inMonth -> p.text
                                else -> p.muted
                            }
                        )
                        if (dayEntries.isNotEmpty()) {
                            Poster(
                                dayEntries.first().item.poster,
                                Modifier.size(width = 22.dp, height = 30.dp)
                            )
                            if (dayEntries.size > 1) {
                                Text(
                                    "+${dayEntries.size - 1}",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) p.onAccent else p.muted
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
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

/**
 * One calendar row: the local day it falls on, its exact instant, the
 * item, and whether [at] is the release date rather than a
 * next-episode airing (mirrors CalendarEventCandidate.isRelease in
 * the .ics export, so both surfaces label the same event alike).
 */
internal data class CalendarEntry(
    val date: LocalDate,
    val at: Long,
    val item: MediaItem,
    val isRelease: Boolean
)

/**
 * Groups upcoming airings and releases by local day, soonest first. Days
 * before [today] are dropped — the calendar only looks forward, so elapsed
 * releases do not pile up in the tab forever (issue #105). Candidates come
 * from [upcomingCalendarEvents], the derivation shared with the .ics
 * export (hunt8 D3): Completed/Dropped titles and weekly projections are
 * treated identically on both surfaces, so a title the tab shows (or the
 * "Next up" hero picks) is always exportable, and vice versa.
 */
internal fun groupCalendarEntries(
    list: List<MediaItem>,
    zone: ZoneId,
    today: LocalDate
): Map<LocalDate, List<CalendarEntry>> {
    val fromMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val entries = upcomingCalendarEvents(list, fromMillis, zone).map { candidate ->
        CalendarEntry(
            date = Instant.ofEpochMilli(candidate.at).atZone(zone).toLocalDate(),
            at = candidate.at,
            item = candidate.item,
            isRelease = candidate.isRelease
        )
    }.sortedWith(compareBy({ it.date }, { it.at }))
    return entries.groupBy { it.date }
}

/**
 * Export picker for the .ics airing calendar (issue #396): every upcoming
 * title starts included; unchecking excludes it from the file. Save goes
 * through SAF, Share through the share sheet, and each row can also add
 * just that episode to the calendar app via intent — none of the three
 * routes needs a calendar permission.
 */
@Composable
private fun CalendarExportDialog(
    candidates: List<CalendarEventCandidate>,
    zone: ZoneId,
    session: Int = 0,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Session-keyed (hunt8 D9): cancelled exclusions do not
    // resurrect on reopen; rotation within a session keeps them.
    var excludedIds by rememberSaveable(session) { mutableStateOf<List<String>>(emptyList()) }
    var includeReminder by rememberSaveable(session) { mutableStateOf(true) }
    // Saveable: rotation with the SAF picker open must not re-enable
    // Share/Save for a second export (M12).
    var busy by rememberSaveable(session) { mutableStateOf(false) }
    // ICS text + count snapshotted at Save tap, so a title whose
    // air time passes while the picker is open still exports (M12).
    var pendingIcsText by rememberSaveable(session) { mutableStateOf<String?>(null) }
    var pendingIcsCount by rememberSaveable(session) { mutableIntStateOf(0) }

    val statusLabels = WatchStatus.entries.associateWith { stringResource(it.labelRes) }
    // Captured via stringResource (configuration-aware) for toast use in
    // callbacks; LocalContext.getString here would trip lint.
    val successTemplate = stringResource(R.string.calendar_export_success)
    val failedTemplate = stringResource(R.string.calendar_export_failed)
    val noAppText = stringResource(R.string.calendar_export_no_app)
    val labels = IcsLabels(
        calendarName = stringResource(R.string.calendar_export_name),
        episodeTemplate = stringResource(R.string.calendar_episode_label),
        seasonSuffixTemplate = stringResource(R.string.calendar_season_suffix),
        releaseLabel = stringResource(R.string.calendar_export_release),
        descriptionTemplate = stringResource(R.string.calendar_export_description),
        statusLabel = { statusLabels[it] ?: it.name }
    )
    val selected = candidates.filter { it.item.id !in excludedIds }
    val rowFmt = remember {
        DateTimeFormatter.ofPattern("EEE, d MMM • HH:mm", Locale.getDefault())
    }
    val checkboxColors = CheckboxDefaults.colors(
        checkedColor = p.primary,
        checkmarkColor = p.onPrimary,
        uncheckedColor = p.muted
    )

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        if (uri == null) {
            busy = false
            pendingIcsText = null
        } else {
            // Snapshot taken at tap time, not whatever is selected
            // when the picker returns (M12).
            val snapshotText = pendingIcsText
            val snapshotCount = pendingIcsCount
            scope.launch {
                try {
                    val result = if (snapshotText != null) {
                        writeAiringIcsText(context, uri, snapshotText, snapshotCount)
                    } else {
                        writeAiringIcs(context, uri, selected, includeReminder, labels)
                    }
                    result
                        .onSuccess { count ->
                            Toast.makeText(
                                context,
                                String.format(Locale.getDefault(), successTemplate, count),
                                Toast.LENGTH_LONG
                            ).show()
                            onDismiss()
                        }
                        .onFailure { err ->
                            Toast.makeText(
                                context,
                                String.format(
                                    Locale.getDefault(), failedTemplate,
                                    err.localizedMessage ?: ""
                                ),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                } finally {
                    busy = false
                    pendingIcsText = null
                }
            }
        }
    }

    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = p.popupContainerColor(),
        title = {
            Text(stringResource(R.string.calendar_export_title), color = p.text)
        },
        text = {
            Column {
                Text(
                    stringResource(R.string.calendar_export_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = p.muted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { excludedIds = emptyList() },
                        enabled = !busy && excludedIds.isNotEmpty()
                    ) {
                        Text(stringResource(R.string.calendar_export_select_all))
                    }
                    TextButton(
                        onClick = { excludedIds = candidates.map { it.item.id } },
                        enabled = !busy && selected.isNotEmpty()
                    ) {
                        Text(stringResource(R.string.calendar_export_select_none))
                    }
                }
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(candidates, key = { it.item.id }, contentType = { "export-row" }) { candidate ->
                        val included = candidate.item.id !in excludedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = included,
                                    enabled = !busy,
                                    role = Role.Checkbox
                                ) { checked ->
                                    excludedIds = if (checked) {
                                        excludedIds - candidate.item.id
                                    } else {
                                        excludedIds + candidate.item.id
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = included,
                                onCheckedChange = null,
                                colors = checkboxColors
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    candidate.item.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = p.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    Instant.ofEpochMilli(candidate.at).atZone(zone).format(rowFmt) +
                                        " • " + icsSummary(candidate, labels)
                                            .substringAfter(" • ", ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = p.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (!addEventToCalendar(context, candidate, labels)) {
                                        Toast.makeText(
                                            context,
noAppText,
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Event,
                                    contentDescription = stringResource(
                                        R.string.calendar_export_add_one,
                                        candidate.item.title
                                    ),
                                    tint = p.muted
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = includeReminder,
                            enabled = !busy,
                            role = Role.Checkbox
                        ) { includeReminder = it }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeReminder,
                        onCheckedChange = null,
                        colors = checkboxColors
                    )
                    Text(
                        stringResource(R.string.calendar_export_reminder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.text
                    )
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    onClick = {
                        if (!busy && selected.isNotEmpty()) {
                            busy = true
                            val snapshot = selected
                            val snapshotReminder = includeReminder
                            scope.launch {
                                try {
                                    shareAiringIcs(context, snapshot, snapshotReminder, labels)
                                        .onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                String.format(
                                                    Locale.getDefault(), failedTemplate,
                                                    err.localizedMessage ?: ""
                                                ),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                    enabled = !busy && selected.isNotEmpty()
                ) {
                    Text(stringResource(R.string.calendar_export_share))
                }
                TextButton(
                    onClick = {
                        if (!busy && selected.isNotEmpty()) {
                            busy = true
                            pendingIcsText = buildAiringIcs(
                                selected, System.currentTimeMillis(),
                                includeReminder, labels,
                            )
                            pendingIcsCount = selected.size
                            saveLauncher.launch("seriee-airing-calendar.ics")
                        }
                    },
                    enabled = !busy && selected.isNotEmpty()
                ) {
                    Text(
                        stringResource(R.string.calendar_export_save),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/**
 * Selected date after browsing to [month]: same day-of-month clamped
 * to the month length, never before [today] (hunt9 M13).
 */
internal fun calendarMonthSelection(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
): LocalDate {
    val day = minOf(selected.dayOfMonth, month.lengthOfMonth())
    val candidate = month.atDay(day)
    return if (candidate.isBefore(today)) today else candidate
}
