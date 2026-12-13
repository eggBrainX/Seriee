package com.seriee.app.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.seriee.app.MainActivity
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.debug.AppLogger
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure eligibility/timing rules for the gentle continue-watching reminder
 * (issue #432).
 *
 * "Untouched" means no watch activity: the newest history event for the
 * title is the baseline, falling back to [MediaItem.updatedAt] for titles
 * whose progress predates history (or arrived by import). A sent marker
 * stores the activity baseline that was already reminded about, so the
 * same stale period can never notify twice; watching again moves the
 * baseline past the marker and starts a fresh period.
 */
internal object StaleWatchingReminderRules {
    const val DAY_MS = 86_400_000L
    const val DEFAULT_DAYS = 14
    const val MIN_DAYS = 1
    const val MAX_DAYS = 90
    val DAY_CHOICES = listOf(7, 14, 21, 30)

    fun coerceDays(days: Int): Int = days.coerceIn(MIN_DAYS, MAX_DAYS)

    /** Only an unfinished, unmuted Watching title can go stale. */
    fun isEligible(item: MediaItem): Boolean =
        item.status == WatchStatus.Watching &&
            !item.notificationsMuted &&
            item.watchedEpisodes > 0 &&
            item.watchedEpisodes < item.totalEpisodes

    /**
     * Newest watch-activity timestamp for [item], or null when neither
     * history nor the item carries a usable one. Future timestamps are
     * clamped to [now] (clock skew must not postpone the reminder by the
     * skew amount), and absurd values are ignored.
     */
    fun lastActivityAt(item: MediaItem, history: List<WatchEvent>, now: Long): Long? {
        val latestEvent = history
            .asSequence()
            .filter { it.itemId == item.id && it.watchedAt > 0L }
            .maxOfOrNull { it.watchedAt }
        val baseline = latestEvent ?: item.updatedAt.takeIf { it > 0L } ?: return null
        return minOf(baseline, now)
    }

    /**
     * When the reminder for the current stale period is due, or null when
     * the title is ineligible or this period was already reminded about
     * ([sentForActivityAt] at/after the current activity baseline).
     */
    fun dueAt(
        item: MediaItem,
        history: List<WatchEvent>,
        days: Int,
        now: Long,
        sentForActivityAt: Long?,
    ): Long? {
        if (!isEligible(item)) return null
        val activity = lastActivityAt(item, history, now) ?: return null
        if (sentForActivityAt != null && sentForActivityAt >= activity) return null
        return activity + coerceDays(days) * DAY_MS
    }

    /** True when the alarm firing now should post the reminder. */
    fun shouldNotify(
        item: MediaItem,
        history: List<WatchEvent>,
        days: Int,
        now: Long,
        sentForActivityAt: Long?,
    ): Boolean {
        val due = dueAt(item, history, days, now, sentForActivityAt) ?: return false
        return now >= due
    }

    /** Whole days since the activity baseline, for the notification copy. */
    fun daysSinceActivity(
        item: MediaItem,
        history: List<WatchEvent>,
        now: Long,
    ): Int {
        val activity = lastActivityAt(item, history, now) ?: return 0
        return ((now - activity) / DAY_MS).toInt().coerceAtLeast(0)
    }
}

/**
 * Arms one inexact alarm per stale-eligible title. This is a nudge, not an
 * air-time alarm, so it never needs the exact-alarm permission: the OS may
 * batch it, and a title that is already overdue when the sweep runs (first
 * enable, boot, restore) is staggered by a minute per title instead of
 * posting a burst of notifications at once.
 *
 * The scheduler never requests the notification permission — Seriee asks
 * once, in-app (standing rule). When notifications are off the alarm still
 * arms; the receiver simply stays silent without consuming the one
 * reminder, so granting permission later (then opening the app or
 * rebooting) still delivers it.
 */
object StaleWatchingReminderScheduler {
    const val CHANNEL_ID = "seriee_continue_watching"

    /** What the currently armed alarm for a title was computed from. */
    private data class ArmedStaleReminder(
        val activityAt: Long,
        val days: Int,
    )

    private val armed = ConcurrentHashMap<String, ArmedStaleReminder>()

    @Volatile
    private var channelEnsured = false

    /**
     * Reconciles every title's alarm with the current settings, library
     * and history. Safe to call on every app open / commit: unchanged
     * alarms are skipped when their PendingIntent still exists (the
     * existence check keeps this honest after a force-stop).
     *
     * Settings and sent markers are supplied by the caller, which
     * already owns a repository: constructing one here on every commit
     * would re-open the settings DataStore from a background sweep.
     */
    fun scheduleAll(
        context: Context,
        items: List<MediaItem>,
        history: List<WatchEvent>,
        enabled: Boolean,
        days: Int,
        sent: Map<String, Long>,
        saveSent: (Map<String, Long>) -> Unit,
        now: Long = System.currentTimeMillis(),
    ) {
        if (!enabled) {
            items.forEach { cancel(context, it.id) }
            return
        }
        // Drop markers for titles that no longer exist so the device-local
        // map cannot grow without bound across deletes/restores.
        val liveIds = items.mapTo(HashSet()) { it.id }
        val prunedSent = sent.filterKeys { it in liveIds }
        if (prunedSent.size != sent.size) {
            saveSent(prunedSent)
        }

        var overdueIndex = 0
        // Oldest activity first, so the longest-paused title is reminded
        // first when several are already overdue.
        val ordered = items.sortedBy {
            StaleWatchingReminderRules.lastActivityAt(it, history, now) ?: Long.MAX_VALUE
        }
        for (item in ordered) {
            val due = StaleWatchingReminderRules.dueAt(
                item, history, days, now, prunedSent[item.id]
            )
            if (due == null) {
                cancel(context, item.id)
                continue
            }
            val activity = StaleWatchingReminderRules.lastActivityAt(item, history, now)
                ?: continue
            val desired = ArmedStaleReminder(activity, days)
            if (armed[item.id] == desired && existingPendingIntent(context, item.id) != null) {
                continue
            }
            val target = if (due <= now) {
                // Already overdue: stagger instead of bursting. The armed
                // cache above keeps later sweeps in this process from
                // pushing this target back again.
                now + overdueIndex++ * 60_000L
            } else {
                due
            }
            arm(context, item.id, target)
            armed[item.id] = desired
        }
    }

    /** Cancels one title's stale-reminder alarm, if any. */
    fun cancel(context: Context, itemId: String) {
        armed.remove(itemId)
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode(itemId),
            intent(context, itemId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pending)
        pending.cancel()
    }

    internal fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.stale_reminder_channel_name),
            // A nudge, not an air-time alarm: no heads-up, user-tunable.
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.stale_reminder_channel_desc)
        }
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
        manager.createNotificationChannel(channel)
    }

    private fun arm(context: Context, itemId: String, target: Long) {
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        if (!channelEnsured) {
            createNotificationChannel(context)
            channelEnsured = true
        }
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode(itemId),
            intent(context, itemId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
        } catch (e: SecurityException) {
            // Some OEM builds gate even inexact alarms; degrade to a plain
            // alarm rather than losing the reminder entirely.
            runCatching { alarmManager.set(AlarmManager.RTC_WAKEUP, target, pending) }
                .onFailure { err ->
                    AppLogger.w("Reminder", "Could not arm stale reminder for $itemId", err)
                }
        }
    }

    private fun existingPendingIntent(context: Context, itemId: String): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            requestCode(itemId),
            intent(context, itemId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun intent(context: Context, itemId: String): Intent =
        Intent(context, StaleWatchingReminderReceiver::class.java).apply {
            data = Uri.parse("seriee://stale-reminder/item/${Uri.encode(itemId)}")
            putExtra(StaleWatchingReminderReceiver.EXTRA_ID, itemId)
        }

    /** Distinct from the airing reminder's request/notification ids. */
    internal fun requestCode(itemId: String): Int = "stale:$itemId".hashCode()
}

/**
 * Fires when a Watching title crosses the stale threshold. Re-validates
 * everything against current storage (the title may have been watched via
 * a widget, muted, completed, deleted, or the feature turned off since
 * the alarm was armed) and posts at most one reminder per stale period.
 */
class StaleWatchingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                handle(appContext, id)
            } catch (err: Throwable) {
                AppLogger.w("Reminder", "Failed to handle stale reminder for $id", err)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun handle(context: Context, id: String) {
        // The one-shot alarm has now fired: invalidate its armed entry
        // (and PendingIntent) regardless of outcome. Otherwise a silent
        // firing (notifications off) leaves armed[id] == desired with the
        // fired PendingIntent still present, and every later sweep skips
        // re-arming — the reminder is lost until process death, even after
        // the user grants permission. The next sweep re-arms if still due.
        StaleWatchingReminderScheduler.cancel(context, id)
        val repo = SerieeRepository.shared(context)
        val item = repo.loadItem(id)
        if (item == null || !repo.loadStaleWatchingReminderEnabled()) {
            StaleWatchingReminderScheduler.cancel(context, id)
            return
        }
        val history = repo.loadHistory()
        val days = repo.loadStaleWatchingReminderDays()
        val sent = repo.loadStaleWatchingReminderSent()
        val now = System.currentTimeMillis()
        if (!StaleWatchingReminderRules.shouldNotify(item, history, days, now, sent[id])) {
            // Not (or no longer) due — e.g. watched from a widget after
            // this alarm was armed. Reconcile so the next period is armed
            // from the new activity baseline.
            StaleWatchingReminderScheduler.scheduleAll(
                context, repo.loadItems(), history,
                enabled = true, days = days, sent = sent,
                saveSent = repo::saveStaleWatchingReminderSent, now = now,
            )
            return
        }
        val activity = StaleWatchingReminderRules.lastActivityAt(item, history, now) ?: return
        if (notify(context, item, history, now)) {
            // Consume the one reminder for this stale period only once it
            // actually posted; a permission-off firing stays deliverable.
            repo.saveStaleWatchingReminderSent(sent + (id to activity))
        }
    }

    /** Returns true only when the notification was actually posted. */
    private fun notify(
        context: Context,
        item: MediaItem,
        history: List<WatchEvent>,
        now: Long,
    ): Boolean {
        val manager = NotificationManagerCompat.from(context)
        // Never request permission from here (ask-once rule): when
        // notifications are off, stay silent and leave the reminder
        // unconsumed for a later sweep.
        if (!manager.areNotificationsEnabled()) return false
        StaleWatchingReminderScheduler.createNotificationChannel(context)
        val channel = manager.getNotificationChannel(
            StaleWatchingReminderScheduler.CHANNEL_ID
        )
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return false
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(MainActivity.EXTRA_OPEN_MEDIA_ID, item.id)
        }
        val tapPending = PendingIntent.getActivity(
            context,
            StaleWatchingReminderScheduler.requestCode(item.id),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pausedDays = StaleWatchingReminderRules.daysSinceActivity(item, history, now)
        // Issue #178 pattern: while the app lock is on, the posted content
        // is generic and VISIBILITY_SECRET — no title on the lockscreen.
        val content = reminderNotificationContent(
            context,
            reminderRedactionRequired(context),
            title = context.getString(R.string.stale_reminder_title, item.title),
            text = context.getString(
                R.string.stale_reminder_body,
                pausedDays,
                item.watchedEpisodes,
                item.totalEpisodes,
            ),
            lockedTitle = context.getString(R.string.stale_reminder_locked_title),
            lockedText = context.getString(R.string.stale_reminder_locked_body),
        )
        val notification = NotificationCompat.Builder(
            context,
            StaleWatchingReminderScheduler.CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setVisibility(content.visibility)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(tapPending)
            .build()
        return try {
            manager.notify(
                StaleWatchingReminderScheduler.requestCode(item.id),
                notification,
            )
            true
        } catch (e: SecurityException) {
            false
        }
    }

    companion object {
        const val EXTRA_ID = "extra_stale_media_id"
    }
}
