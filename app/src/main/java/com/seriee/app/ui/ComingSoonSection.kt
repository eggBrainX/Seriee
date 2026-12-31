package com.seriee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.ReleaseSchedules
import com.seriee.app.data.SchedulePrecision
import com.seriee.app.data.ScheduleRefetchEntry
import com.seriee.app.data.ScheduleRefetchKind
import com.seriee.app.data.ScheduleRefetchState
import com.seriee.app.reminder.ReminderScheduler

/**
 * Coming Soon list on the Calendar tab: every Coming Soon title at
 * its real schedule precision (exact date, month-year, or TBA —
 * never an invented day), the batch "refetch dates" action with
 * x/N progress and per-title results, manual-schedule confirmation
 * prompts, and the optional periodic re-check toggle. Surfaces and
 * shapes follow the active theme like the Calendar cards.
 */
@Composable
internal fun ComingSoonSection(
    items: List<MediaItem>,
    refetchState: ScheduleRefetchState,
    periodicCheck: Boolean,
    onTogglePeriodic: (Boolean) -> Unit,
    onRefetch: () -> Unit,
    onCancelRefetch: () -> Unit,
    onConfirmProposal: (String) -> Unit,
    onDismissProposal: (String) -> Unit,
    onClearResults: () -> Unit,
    onOpen: (MediaItem) -> Unit,
) {
    if (items.isEmpty()) return
    val p = LocalPalette.current
    val context = LocalContext.current
    val candidateCount = items.count { ReleaseSchedules.needsRefetch(it) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.coming_soon_section_title),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                )
                Text(
                    stringResource(
                        R.string.coming_soon_section_subtitle, candidateCount
                    ),
                    fontSize = 11.sp,
                    color = p.muted,
                )
            }
            if (refetchState.running) {
                TextButton(onClick = onCancelRefetch) {
                    Text(
                        stringResource(R.string.cancel),
                        color = p.primaryForeground,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else if (candidateCount > 0) {
                TextButton(onClick = onRefetch) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = p.primaryForeground,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.coming_soon_refetch_button),
                        color = p.primaryForeground,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        if (refetchState.running || refetchState.finished) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .comingSoonSurface(p)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (refetchState.running) {
                            stringResource(
                                R.string.coming_soon_refetch_progress,
                                refetchState.done,
                                refetchState.total,
                            )
                        } else {
                            stringResource(
                                R.string.coming_soon_refetch_done,
                                refetchState.total,
                            )
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text,
                        modifier = Modifier.weight(1f),
                    )
                    if (!refetchState.running) {
                        TextButton(onClick = onClearResults) {
                            Text(
                                stringResource(R.string.coming_soon_refetch_clear),
                                color = p.primaryForeground,
                            )
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = {
                        if (refetchState.total == 0) {
                            0f
                        } else {
                            refetchState.done.toFloat() / refetchState.total
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = p.reminder,
                    trackColor = p.chip,
                )
                refetchState.entries.forEach { entry ->
                    RefetchEntryRow(
                        entry = entry,
                        pending = entry.itemId in refetchState.pendingConfirmations,
                        onConfirm = { onConfirmProposal(entry.itemId) },
                        onDismiss = { onDismissProposal(entry.itemId) },
                    )
                }
            }
        }

        items.forEach { item ->
            val schedule = ReleaseSchedules.of(item)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .comingSoonSurface(p)
                    .clickable(role = Role.Button) { onOpen(item) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Poster(item.poster, Modifier.size(width = 40.dp, height = 56.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        ReminderScheduler.formatSchedule(context, schedule),
                        fontSize = 11.sp,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) {
                            FontFamily.Monospace
                        } else {
                            FontFamily.Default
                        },
                        color = p.reminderForeground,
                    )
                    if (item.scheduleManual) {
                        Text(
                            stringResource(R.string.schedule_manual_badge),
                            fontSize = 10.sp,
                            color = p.muted,
                        )
                    }
                }
                if (schedule.precision == SchedulePrecision.Exact &&
                    item.reminderEnabled
                ) {
                    Icon(
                        Icons.Filled.NotificationsActive,
                        contentDescription = stringResource(
                            R.string.release_reminder_title
                        ),
                        tint = p.reminderForeground,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .themedSurface(themedLoadingShape(p), p.chip)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        stringResource(schedule.precision.labelRes),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.coming_soon_periodic_title),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.text,
                )
                Text(
                    stringResource(R.string.coming_soon_periodic_desc),
                    fontSize = 11.sp,
                    color = p.muted,
                )
            }
            val periodicLabel = stringResource(R.string.coming_soon_periodic_title)
            Switch(
                checked = periodicCheck,
                onCheckedChange = onTogglePeriodic,
                modifier = Modifier.semantics { contentDescription = periodicLabel },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = contrastOn(p.reminder),
                    checkedTrackColor = p.reminder,
                ),
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun RefetchEntryRow(
    entry: ScheduleRefetchEntry,
    pending: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scheduleLabel = entry.schedule?.let {
        ReminderScheduler.formatSchedule(context, it)
    }.orEmpty()
    val text = when (entry.kind) {
        ScheduleRefetchKind.Updated -> stringResource(
            R.string.coming_soon_result_updated, entry.title, scheduleLabel
        )
        ScheduleRefetchKind.Unchanged -> stringResource(
            R.string.coming_soon_result_unchanged, entry.title, scheduleLabel
        )
        ScheduleRefetchKind.StillTba -> stringResource(
            R.string.coming_soon_result_still_tba, entry.title, scheduleLabel
        )
        ScheduleRefetchKind.NeedsConfirmation -> stringResource(
            R.string.coming_soon_result_needs_confirmation,
            entry.title,
            scheduleLabel,
        )
        ScheduleRefetchKind.NoSource -> stringResource(
            R.string.coming_soon_result_no_source, entry.title
        )
        ScheduleRefetchKind.Failed -> stringResource(
            R.string.coming_soon_result_failed, entry.title
        )
    }
    Column {
        Text(text, fontSize = 11.sp, color = p.muted)
        if (pending) {
            Row {
                TextButton(onClick = onConfirm) {
                    Text(
                        stringResource(R.string.coming_soon_confirm_use_date),
                        color = p.primaryForeground,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        stringResource(R.string.coming_soon_confirm_keep_mine),
                        color = p.muted,
                    )
                }
            }
        }
    }
}

/** Calendar-card surface: shape and fill follow the active theme. */
@Composable
private fun Modifier.comingSoonSurface(p: SeriePalette): Modifier {
    val shape = themedLoadingShape(p)
    return this.then(
        when {
            p.isMetro -> Modifier.clip(shape).background(p.card)
            p.isCyber || p.isNeoBrutalist || p.isGlass ->
                Modifier.liquidGlass(shape = shape)
            else -> Modifier
                .themedSurface(shape, p.card)
        }
    )
}
