package com.seriee.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.seriee.app.R
import com.seriee.app.data.AiringApply
import com.seriee.app.data.AiringRefresher
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchStatus
import com.seriee.app.debug.AppLogger
import com.seriee.app.widget.SerieeWidgetProvider
import kotlinx.coroutines.runBlocking

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val episode = intent.getIntExtra(EXTRA_EPISODE, 0)
        val season = intent.getIntExtra(EXTRA_SEASON, 0)
        val snoozeMs = intent.getLongExtra(EXTRA_SNOOZE_MS, 0L)
        val snoozeMode = intent.getStringExtra(EXTRA_SNOOZE_MODE)
        val isSnoozedRefire = intent.getBooleanExtra(EXTRA_SNOOZED_REFIRE, false)
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                handle(appContext, id, episode, season, snoozeMs, snoozeMode, isSnoozedRefire)
            } catch (err: Throwable) {
                AppLogger.w("Reminder", "Failed to handle reminder for $id", err)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun handle(
        context: Context, id: String, episode: Int, season: Int = 0,
        snoozeMs: Long = 0L, snoozeMode: String? = null,
        isSnoozedRefire: Boolean = false,
    ) {
        if (snoozeMs > 0 || snoozeMode != null) {
            // Snooze action: dismiss now, re-notify after the delay via a
            // one-shot alarm that carries no snooze extra of its own chain
            // limit (the re-fired notification offers snooze again).
            androidx.core.app.NotificationManagerCompat.from(context)
                .cancel(
                    reminderNotificationTag(REMINDER_NS_AIRING, id),
                    reminderNotificationId(REMINDER_NS_AIRING, id),
                )
            // "Tomorrow 08:00" is computed at tap time, not frozen when
            // the notification was posted (hunt10 M2).
            val delay = if (snoozeMode == SNOOZE_TOMORROW) snoozeTomorrowMs() else snoozeMs
            ReminderScheduler.scheduleSnooze(context, id, episode, season, delay)
            return
        }
        // Hunt5 D-M4: this one-shot alarm has fired — invalidate its
        // armed-cache entry up front (as the stale receiver does), or
        // a later sweep with the same target skips re-arming an alarm
        // that was already consumed.
        // A snoozed re-fire must not invalidate the main alarm's armed
        // cache/persisted id (hunt10 M2).
        if (!isSnoozedRefire) ReminderScheduler.onReminderFired(context, id)
        val repo = SerieeRepository(context)
        val item = repo.loadItem(id)
        // Ghost-alarm guard (issue #153): the title may have been deleted,
        // reminder-disabled, muted, completed or dropped after this alarm
        // was armed (e.g. a replace-restore). Stay silent instead of
        // notifying for a title that no longer wants reminders — and
        // cancel the orphan alarm instead of leaving it to wake the
        // device again (hunt5 D-M5).
        if (item == null) {
            ReminderScheduler.cancelReminder(context, id)
            return
        }
        if (!item.reminderEnabled || item.notificationsMuted ||
            item.status == WatchStatus.Completed || item.status == WatchStatus.Dropped
        ) {
            ReminderScheduler.scheduleReminder(context, item)
            return
        }

        try {
            notify(context, item, episode, season)
        } finally {
            // Hunt5 D-M4: re-arm the next episode even when notify()
            // throws (resource/OEM failure) — one bad post must not
            // break the chain until the next app open.
            rearmNext(context, repo, item)
        }
    }

    private fun notify(context: Context, item: MediaItem, episode: Int, season: Int = 0) {
        val typeLabel = context.getString(item.type.labelRes)
        // Hunt9 #10: say when it actually airs. Early timings
        // (DayBefore / OneHourBefore / MorningOf) and snoozed re-fires
        // used to claim "airs today / now airing" regardless, using
        // the alarm's stale episode extra even after the user watched
        // it or the schedule moved.
        val now = System.currentTimeMillis()
        val airAt = item.nextAirAt
            ?: com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
        val seasonRow = com.seriee.app.data.OngoingSeasonRules.reminderSeason(item)
        val alreadyWatched = episode > 0 && seasonRow != null &&
            seasonRow.currentEp >= episode &&
            (season == 0 || seasonRow.number == season)
        if (alreadyWatched) return
        val upcoming = airAt != null && airAt > now + 5 * 60_000L
        val whenLabel = airAt?.let {
            ReminderScheduler.formatShortDateTime(context, it)
        }.orEmpty()

        ReminderScheduler.createNotificationChannel(context)

        val tapPending = reminderTapPendingIntent(context, REMINDER_NS_AIRING, item.id)

        // Issue #178: redact title/episode/type while the app lock is on.
        val content = reminderNotificationContent(
            context,
            reminderRedactionRequired(context),
            title = when {
                upcoming && episode > 0 ->
                    context.getString(R.string.reminder_episode_upcoming_title, episode, whenLabel)
                upcoming ->
                    context.getString(R.string.reminder_upcoming_title, item.title, whenLabel)
                episode > 0 -> context.getString(R.string.airing_episode_today_title, episode)
                else -> context.getString(R.string.airing_today_title, item.title)
            },
            text = when {
                upcoming ->
                    context.getString(R.string.reminder_upcoming_body, typeLabel, item.title, whenLabel)
                episode > 0 -> context.getString(R.string.airing_episode_today_body, typeLabel, item.title)
                else -> context.getString(R.string.airing_today_body, typeLabel, item.title)
            },
        )
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.text))
            .setGroup(REMINDER_GROUP)
            .setVisibility(content.visibility)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tapPending)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .addAction(0, context.getString(R.string.reminder_snooze_1h),
                snoozePendingIntent(context, item.id, episode, season, 60L * 60 * 1000))
            .addAction(0, context.getString(R.string.reminder_snooze_tomorrow),
                snoozePendingIntent(context, item.id, episode, season, 0L, SNOOZE_TOMORROW))
            .build()

        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            AppLogger.w("Reminder", "Notifications disabled; airing reminder not posted")
            return
        }
        val channel = manager.getNotificationChannel(ReminderScheduler.CHANNEL_ID)
        if (channel != null &&
            channel.importance == android.app.NotificationManager.IMPORTANCE_NONE
        ) return
        try {
            manager.notify(
                reminderNotificationTag(REMINDER_NS_AIRING, item.id),
                reminderNotificationId(REMINDER_NS_AIRING, item.id), notification,
            )
        } catch (e: SecurityException) {
            // Notification permission might be revoked
        }
    }

    /**
     * Re-arms the alarm for the next episode (issue #152): refresh this
     * title's airing state from its source, persist any change, then let
     * the scheduler pick the new target. If the refresh yields nothing
     * (offline, finished show, no source), fall back to the locally
     * known dates (issue #287): a premiere alarm firing while the next
     * episode's airtime is already stored must still arm that episode
     * instead of breaking the chain until the next app open. When no
     * future target is known either, the scheduler cancels as before.
     */
    private fun rearmNext(context: Context, repo: SerieeRepository, item: MediaItem) {
        // Arm the locally-known next target FIRST (hunt10 H1): the
        // network refresh below can outlive the goAsync window, and a
        // killed process must not leave the chain unarmed. A changed
        // refresh simply re-arms over this.
        runCatching {
            repo.loadItem(item.id)?.let { ReminderScheduler.scheduleReminder(context, it) }
        }.onFailure { err -> AppLogger.w("Reminder", "Local re-arm failed", err) }
        val metadataRepo = MetadataRepository()
        val refresher = AiringRefresher(metadataRepo::fetchAiring, metadataRepo::fetchTvmazeAiring)
        val result = runCatching { runBlocking { refresher.refresh(listOf(item)) } }
            .onFailure { err -> AppLogger.w("Reminder", "Airing refresh failed for ${item.id}", err) }
            .getOrNull()
        if (result == null || !result.updates.containsKey(item.id)) {
            // Re-read so a concurrent edit/delete wins over the snapshot
            // this alarm was armed from.
            val current = repo.loadItem(item.id) ?: return
            ReminderScheduler.scheduleReminder(context, current)
            return
        }

        // Merge onto a freshly-read list so edits made while the fetch was
        // in flight win, mirroring the ViewModel's airing refresh.
        val applied = AiringApply.apply(repo.loadItems(), result)
        if (applied.changed) {
            repo.saveItems(applied.items)
            SerieeWidgetProvider.notifyChanged(context)
        }
        val updated = applied.items.firstOrNull { it.id == item.id } ?: return
        ReminderScheduler.scheduleReminder(context, updated)
    }

    private fun snoozePendingIntent(
        context: Context, id: String, episode: Int, season: Int, delayMs: Long,
        mode: String? = null,
    ): android.app.PendingIntent {
        val key = mode ?: delayMs.toString()
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            data = android.net.Uri.parse("seriee://reminder/snooze/${android.net.Uri.encode(id)}/$key")
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_EPISODE, episode)
            putExtra(EXTRA_SEASON, season)
            putExtra(EXTRA_SNOOZE_MS, delayMs)
            if (mode != null) putExtra(EXTRA_SNOOZE_MODE, mode)
        }
        return android.app.PendingIntent.getBroadcast(
            context, ("snooze:$id:$key").hashCode(), intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun snoozeTomorrowMs(): Long {
        val zone = java.time.ZoneId.systemDefault()
        val target = java.time.LocalDate.now(zone).plusDays(1).atTime(8, 0).atZone(zone)
        return (target.toInstant().toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(60_000L)
    }

    companion object {
        const val EXTRA_ID = "extra_media_id"
        const val EXTRA_TITLE = "extra_media_title"
        const val EXTRA_TYPE = "extra_media_type"
        const val EXTRA_EPISODE = "extra_episode"
        const val EXTRA_SEASON = "extra_season"
        const val EXTRA_SNOOZE_MS = "extra_snooze_ms"
        const val EXTRA_SNOOZE_MODE = "extra_snooze_mode"
        const val EXTRA_SNOOZED_REFIRE = "extra_snoozed_refire"
        const val SNOOZE_TOMORROW = "tomorrow"
    }
}
