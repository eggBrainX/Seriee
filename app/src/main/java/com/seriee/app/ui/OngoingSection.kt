package com.seriee.app.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.OngoingSeasonRules
import com.seriee.app.data.ReminderTiming
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.reminder.ReminderScheduler
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/**
 * Ongoing & seasons settings in the detail sheet: active season, aired
 * progress (x / aired · total), weekly schedule + manual override,
 * reminder timing/season, follow-next-season, spoiler guard, catch-up,
 * hiatus/finale/newly-aired badges, day-H stats, Completed offer.
 * All colours come from the palette; every control is >=48dp.
 */
@Composable
internal fun OngoingSection(
    item: MediaItem,
    history: List<WatchEvent>,
    now: Long,
    onUpdate: (MediaItem) -> Unit,
    onUpdateStatus: ((WatchStatus) -> Unit)?,
) {
    val p = LocalPalette.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val zone = remember { ZoneId.systemDefault() }
    val active = OngoingSeasonRules.activeSeason(item) ?: return
    val aired = OngoingSeasonRules.airedCount(item, active, now)
    val catchUp = OngoingSeasonRules.catchUpCount(item, active, now)
    val schedule = OngoingSeasonRules.weeklySchedule(item, zone)
    var dayMenu by remember(item.id) { mutableStateOf(false) }

    val ongoingAiredA11y = stringResource(
        R.string.ongoing_season_aired_a11y, active.number, aired
    )
    Spacer(Modifier.height(16.dp))
    Text(
        stringResource(R.string.ongoing_section),
        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.muted,
    )
    Spacer(Modifier.height(6.dp))
    val badges = buildList {
        if (OngoingSeasonRules.isNewlyAired(item, now)) add(stringResource(R.string.ongoing_newly_aired))
        if (OngoingSeasonRules.isHiatus(item, now)) add(stringResource(R.string.ongoing_hiatus))
        if (OngoingSeasonRules.isFinale(item, active)) add(stringResource(R.string.ongoing_finale))
    }
    Text(
        stringResource(R.string.ongoing_active_season, active.number) + " · " +
            stringResource(
                R.string.ongoing_aired_progress,
                active.currentEp.coerceAtMost(aired), aired, active.totalEp.coerceAtLeast(1),
            ) + if (badges.isEmpty()) "" else " · " + badges.joinToString(" · "),
        fontSize = 14.sp, color = p.text,
        modifier = Modifier.semantics {
            contentDescription = ongoingAiredA11y
        },
    )
    if (catchUp > 0) {
        Text(
            stringResource(R.string.ongoing_catchup, catchUp) +
                if (item.episodeDurationMin > 0) " · " + stringResource(
                    R.string.ongoing_catchup_estimate, catchUp * item.episodeDurationMin
                ) else "",
            fontSize = 13.sp, color = p.muted,
        )
    }
    val nextAir = OngoingSeasonRules.projectedNextAir(item, now, zone)
    // Projected weekly date belongs to aired+1, not the stale stored
    // nextEpisode (hunt9 #17); a future stored airtime keeps its own.
    val projectedSeason = OngoingSeasonRules.reminderSeason(item) ?: active
    val projectedEpisode = if (item.nextAirAt != null && item.nextAirAt > now) {
        item.nextEpisode
    } else {
        (OngoingSeasonRules.airedCount(item, projectedSeason, now) + 1)
            .takeIf { projectedSeason.totalEp <= 0 || it <= projectedSeason.totalEp }
    }
    if (nextAir != null && projectedEpisode != null) {
        Text(
            stringResource(
                R.string.ongoing_next_episode,
                if (item.nextAirAt != null && item.nextAirAt > now) {
                    item.nextEpisodeSeason ?: active.number
                } else projectedSeason.number,
                projectedEpisode,
                ReminderScheduler.formatReleaseDate(
                    androidx.compose.ui.platform.LocalContext.current, nextAir
                ),
            ),
            fontSize = 13.sp, color = p.muted,
        )
    }
    if (schedule != null) {
        Text(
            stringResource(
                R.string.ongoing_weekly_schedule,
                schedule.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
                schedule.time.format(DateTimeFormatter.ofPattern("HH:mm")),
            ) + " · " + stringResource(
                if (schedule.manual) R.string.ongoing_schedule_manual
                else R.string.ongoing_schedule_auto
            ),
            fontSize = 13.sp, color = p.muted,
        )
    }
    val stats = remember(
        item.id, history, now, item.scheduleOverrideDay,
        item.scheduleOverrideMinute, item.nextAirAt, item.lastAiredAt,
    ) { OngoingSeasonRules.stats(item, history, now, zone) }
    if (stats.sampled > 0) {
        Text(
            stringResource(R.string.ongoing_stats, stats.dayHPercent, stats.weeklyStreak),
            fontSize = 13.sp, color = p.muted,
        )
    }

    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.ongoing_reminder_timing), fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold, color = p.muted)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ReminderTiming.entries.forEach { timing ->
            val label = stringResource(
                when (timing) {
                    ReminderTiming.AtRelease -> R.string.reminder_timing_release
                    ReminderTiming.OneHourBefore -> R.string.reminder_timing_1h
                    ReminderTiming.MorningOf -> R.string.reminder_timing_morning
                    ReminderTiming.DayBefore -> R.string.reminder_timing_day_before
                }
            )
            OngoingChip(label, selected = item.reminderTiming == timing) {
                // Timing choice must not silently re-enable an
                // opted-out reminder (hunt9 #17).
                onUpdate(item.copy(reminderTiming = timing))
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.ongoing_reminder_season), fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold, color = p.muted)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OngoingChip(
            stringResource(R.string.ongoing_reminder_season_auto),
            selected = item.reminderSeason == null,
        ) { onUpdate(item.copy(reminderSeason = null)) }
        item.effectiveSeasons.forEach { season ->
            OngoingChip("S${season.number}", selected = item.reminderSeason == season.number) {
                onUpdate(item.copy(reminderSeason = season.number))
            }
        }
    }

    OngoingToggle(
        stringResource(R.string.ongoing_follow_next), item.followNextSeason,
    ) { onUpdate(item.copy(followNextSeason = it)) }
    OngoingToggle(
        stringResource(R.string.ongoing_spoiler_guard), item.spoilerGuardUnaired,
    ) { onUpdate(item.copy(spoilerGuardUnaired = it)) }

    // Manual schedule override: day chips + hour stepper, clearable.
    Spacer(Modifier.height(4.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OngoingChip(stringResource(R.string.ongoing_schedule_day), selected = dayMenu) {
            dayMenu = !dayMenu
        }
        if (item.scheduleOverrideDay != null) {
            OngoingChip(stringResource(R.string.ongoing_clear_override), selected = false) {
                onUpdate(item.copy(scheduleOverrideDay = null, scheduleOverrideMinute = null))
            }
        }
    }
    if (dayMenu) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            (1..7).forEach { day ->
                val name = java.time.DayOfWeek.of(day)
                    .getDisplayName(TextStyle.SHORT, locale)
                OngoingChip(name, selected = item.scheduleOverrideDay == day) {
                    onUpdate(
                        item.copy(
                            scheduleOverrideDay = day,
                            scheduleOverrideMinute = item.scheduleOverrideMinute
                                ?: schedule?.time?.let { it.hour * 60 + it.minute } ?: 18 * 60,
                        )
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(8, 12, 17, 18, 19, 20, 21).forEach { hour ->
                OngoingChip(
                    "%02d:00".format(hour),
                    selected = (item.scheduleOverrideMinute ?: -1) / 60 == hour,
                ) {
                    onUpdate(
                        item.copy(
                            scheduleOverrideDay = item.scheduleOverrideDay
                                ?: schedule?.dayOfWeek?.value ?: 6,
                            scheduleOverrideMinute = hour * 60,
                        )
                    )
                }
            }
        }
    }

    val seasonDone = aired >= active.totalEp.coerceAtLeast(1) &&
        active.currentEp >= active.totalEp.coerceAtLeast(1) && !item.airing
    if (seasonDone && item.status != WatchStatus.Completed && onUpdateStatus != null) {
        Spacer(Modifier.height(8.dp))
        OngoingChip(stringResource(R.string.ongoing_completed_offer), selected = false) {
            onUpdateStatus(WatchStatus.Completed)
        }
    }
}

@Composable
private fun OngoingChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Box(
        Modifier.heightIn(min = 48.dp)
            .themedSurface(RoundedCornerShape(50), if (selected) p.primary else p.chip)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) p.onPrimary else p.text)
    }
}

@Composable
private fun OngoingToggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 14.sp, color = p.text, modifier = Modifier.weight(1f))
        SerieeSwitch(checked = checked, onCheckedChange = onChange)

    }
}
