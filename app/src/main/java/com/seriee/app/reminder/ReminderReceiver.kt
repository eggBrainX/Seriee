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
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                handle(appContext, id, episode)
            } catch (err: Throwable) {
                AppLogger.w("Reminder", "Failed to handle reminder for $id", err)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun handle(context: Context, id: String, episode: Int) {
        // Hunt5 D-M4: this one-shot alarm has fired — invalidate its
        // armed-cache entry up front (as the stale receiver does), or
        // a later sweep with the same target skips re-arming an alarm
        // that was already consumed.
        ReminderScheduler.onReminderFired(context, id)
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
            notify(context, item, episode)
        } finally {
            // Hunt5 D-M4: re-arm the next episode even when notify()
            // throws (resource/OEM failure) — one bad post must not
            // break the chain until the next app open.
            rearmNext(context, repo, item)
        }
    }

    private fun notify(context: Context, item: MediaItem, episode: Int) {
        val typeLabel = context.getString(item.type.labelRes)

        ReminderScheduler.createNotificationChannel(context)

        val tapPending = reminderTapPendingIntent(context, REMINDER_NS_AIRING, item.id)

        // Issue #178: redact title/episode/type while the app lock is on.
        val content = reminderNotificationContent(
            context,
            reminderRedactionRequired(context),
            title = if (episode > 0) context.getString(R.string.airing_episode_today_title, episode)
                else context.getString(R.string.airing_today_title, item.title),
            text = if (episode > 0) context.getString(R.string.airing_episode_today_body, typeLabel, item.title)
                else context.getString(R.string.airing_today_body, typeLabel, item.title),
        )
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setVisibility(content.visibility)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tapPending)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(reminderNotificationId(REMINDER_NS_AIRING, item.id), notification)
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

    companion object {
        const val EXTRA_ID = "extra_media_id"
        const val EXTRA_TITLE = "extra_media_title"
        const val EXTRA_TYPE = "extra_media_type"
        const val EXTRA_EPISODE = "extra_episode"
    }
}
