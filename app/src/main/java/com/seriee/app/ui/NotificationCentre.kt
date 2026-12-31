package com.seriee.app.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.AiringRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.reminder.ReminderScheduler

/** One row of the notification centre. */
data class NotificationEntry(
    val item: MediaItem,
    val detail: String
)

/**
 * Vetro P2a: the two notification-centre sections, computed purely from the
 * library. Muted titles are always excluded.
 *
 * Returns (airing with a known next episode, quiet reminders) where a quiet
 * reminder is an unfinished title nobody has touched for over three weeks.
 */
fun notificationCentreEntries(
    context: Context,
    items: List<MediaItem>,
    now: Long = System.currentTimeMillis(),
    history: List<WatchEvent> = emptyList()
): Pair<List<NotificationEntry>, List<NotificationEntry>> {
    val airing = items
        .filter {
            // Reminder-disabled titles do not belong in a reminder
            // centre (hunt9 #22); past airings bounded to 7 days.
            !it.notificationsMuted && it.reminderEnabled &&
                AiringRules.isOngoing(it) && it.nextAirAt != null &&
                it.nextAirAt >= now - 7L * 86_400_000L &&
                (it.status == WatchStatus.Watching || it.status == WatchStatus.OnHold ||
                    it.status == WatchStatus.ComingSoon)
        }
        .sortedWith(
            compareBy<MediaItem> { if ((it.nextAirAt ?: 0L) >= now) 0 else 1 }
                .thenBy { it.nextAirAt }
        )
        .take(50)
        .map { item ->
            NotificationEntry(
                item = item,
                detail = listOfNotNull(
                    item.nextEpisode?.let { ep ->
                        item.nextEpisodeSeason?.let { season -> "S${season}E$ep" }
                            ?: "E$ep"
                    },
                    item.nextAirAt?.let { ts ->
                        // A nextAirAt on a past local day already aired;
                        // labelling it "today" forever was issue #288.
                        val zone = java.time.ZoneId.systemDefault()
                        val airDay = java.time.Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
                        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                        val days = ReminderScheduler.daysUntilRelease(ts, now)
                        when {
                            airDay.isBefore(today) ->
                                context.getString(R.string.notification_aired)
                            days > 0 -> context.getString(R.string.notification_in_days, days)
                            else -> context.getString(R.string.notification_today)
                        }
                    }
                ).joinToString(" • ")
            )
        }
    val quietCutoff = now - 21L * 86_400_000L
    // Quiet is measured from watch history, not updatedAt: a poster
    // or rating edit must not reset the quiet clock (hunt9 #22).
    val lastWatchById = history.asSequence()
        .filter { it.watchedAt in 1..now }
        .groupBy { it.itemId }
        .mapValues { (_, events) -> events.maxOf { it.watchedAt } }
    val airingIds = airing.map { it.item.id }.toSet()
    val quiet = items
        .filter {
            !it.notificationsMuted && it.id !in airingIds &&
                (it.status == WatchStatus.Watching || it.status == WatchStatus.OnHold) &&
                it.watchedEpisodes > 0 &&
                (it.totalEpisodes == 0 || it.watchedEpisodes < it.totalEpisodes) &&
                (lastWatchById[it.id] ?: it.updatedAt) in 1 until quietCutoff
        }
        .sortedBy { lastWatchById[it.id] ?: it.updatedAt }
        .take(50)
        .map { item ->
            val days = ((now - (lastWatchById[item.id] ?: item.updatedAt)) /
                86_400_000L).toInt()
            NotificationEntry(
                item = item,
                detail = context.getString(
                    R.string.notification_paused_detail,
                    days, item.watchedEpisodes, item.totalEpisodes
                )
            )
        }
    return airing to quiet
}

@Composable
fun NotificationCentreDialog(
    items: List<MediaItem>,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    history: List<WatchEvent> = emptyList()
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    // Re-tick so "today/in N days" rolls over at midnight.
    val now = rememberNow()
    val (airing, quiet) = remember(items, context, history, now) {
        notificationCentreEntries(context, items, now, history)
    }

    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = onDismiss,
        containerColor = p.popupContainerColor(),
        title = {
            Text(
                stringResource(R.string.notification_centre_title),
                fontWeight = FontWeight.Bold,
                color = p.text
            )
        },
        text = {
            if (airing.isEmpty() && quiet.isEmpty()) {
                Text(
                    stringResource(R.string.notification_centre_empty),
                    fontSize = 13.sp,
                    color = p.muted
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (airing.isNotEmpty()) {
                        item(key = "nc-airing-head", contentType = "head") {
                            Text(
                                stringResource(R.string.notification_centre_airing),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                        items(airing, key = { "airing-${it.item.id}" }, contentType = { "row" }) { entry ->
                            NotificationRow(entry) { onOpen(entry.item.id) }
                        }
                    }
                    if (quiet.isNotEmpty()) {
                        item(key = "nc-quiet-head", contentType = "head") {
                            Text(
                                stringResource(R.string.notification_centre_quiet),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                        items(quiet, key = { "quiet-${it.item.id}" }, contentType = { "row" }) { entry ->
                            NotificationRow(entry) { onOpen(entry.item.id) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

@Composable
private fun NotificationRow(entry: NotificationEntry, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.item.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.detail.isNotBlank()) {
                Text(
                    entry.detail,
                    fontSize = 12.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
