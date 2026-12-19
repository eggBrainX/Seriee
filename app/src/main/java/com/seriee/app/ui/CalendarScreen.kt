package com.seriee.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchStatus
import kotlinx.coroutines.launch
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

    // .ics export (issue #396): upcoming titles the user can include or
    // exclude per title, then save/share as one calendar file.
    val exportCandidates = remember(list, now) { upcomingCalendarEvents(list, now) }
    var showExport by rememberSaveable { mutableStateOf(false) }
    if (showExport) {
        CalendarExportDialog(
            candidates = exportCandidates,
            zone = zone,
            onDismiss = { showExport = false }
        )
    }

    LazyColumn(
        // Saveable holder: scroll survives rotation/pager disposal (#187).
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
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
                    TextButton(onClick = { showExport = true }) {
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
            items(dayEntries, key = { "cal-${it.item.id}-${it.at}" }, contentType = { "entry" }) { (_, at, item, isRelease) ->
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
                        // Label follows the date that actually won
                        // grouping, not merely whether an episode
                        // number is known: a stale past nextAirAt
                        // with a future releaseDate is a release even
                        // though nextEpisode is still set, and a
                        // winning nextAirAt with no known episode
                        // number is an airing, not a release.
                        val epLabel = when {
                            isRelease -> stringResource(R.string.calendar_released)
                            item.nextEpisode != null ->
                                stringResource(R.string.calendar_episode_label, item.nextEpisode) +
                                    (item.nextEpisodeSeason?.let { season ->
                                        " " + stringResource(R.string.calendar_season_group, season)
                                    } ?: "")
                            else -> stringResource(R.string.calendar_airing)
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
        val projected = com.seriee.app.data.OngoingSeasonRules.projectedNextAir(
            item, today.atStartOfDay(zone).toInstant().toEpochMilli(), zone
        )
        val at = listOfNotNull(projected, item.nextAirAt, item.releaseDate)
            .filter { !Instant.ofEpochMilli(it).atZone(zone).toLocalDate().isBefore(today) }
            .minOrNull() ?: return@mapNotNull null
        val date = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        // A tie (premiere: release and first airing are the same
        // instant) counts as the airing, like the .ics export.
        CalendarEntry(
            date = date,
            at = at,
            item = item,
            isRelease = at == item.releaseDate && at != item.nextAirAt
        )
    }
        .sortedWith(compareBy({ it.date }, { it.at }))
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
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var excludedIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var includeReminder by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }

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
        } else {
            scope.launch {
                try {
                    writeAiringIcs(context, uri, selected, includeReminder, labels)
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
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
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
                        enabled = excludedIds.isNotEmpty()
                    ) {
                        Text(
                            stringResource(R.string.calendar_export_select_all),
                            color = p.primaryForeground
                        )
                    }
                    TextButton(
                        onClick = { excludedIds = candidates.map { it.item.id } },
                        enabled = selected.isNotEmpty()
                    ) {
                        Text(
                            stringResource(R.string.calendar_export_select_none),
                            color = p.primaryForeground
                        )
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
                            scope.launch {
                                try {
                                    shareAiringIcs(context, selected, includeReminder, labels)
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
                    Text(
                        stringResource(R.string.calendar_export_share),
                        color = p.primaryForeground
                    )
                }
                TextButton(
                    onClick = {
                        if (!busy && selected.isNotEmpty()) {
                            busy = true
                            saveLauncher.launch("seriee-airing-calendar.ics")
                        }
                    },
                    enabled = !busy && selected.isNotEmpty()
                ) {
                    Text(
                        stringResource(R.string.calendar_export_save),
                        color = p.primaryForeground,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = p.muted)
            }
        }
    )
}
