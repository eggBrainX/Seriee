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
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.debug.AppLogger
import org.json.JSONObject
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
    fun isEligible(item: MediaItem): Boolean {
        if (item.status != WatchStatus.Watching || item.notificationsMuted) return false
        if (item.watchedEpisodes <= 0) return false
        // Hunt9 #12: an unknown total (0) is not "finished" — such
        // titles were never eligible. Use the raw known total, not
        // totalEpisodes' coerced-at-least-1 sum.
        val knownTotal = if (item.type == com.seriee.app.data.MediaType.Movie) 1
            else if (item.seasons.isNotEmpty()) item.seasons.sumOf { it.totalEp.coerceAtLeast(0) }
            else item.totalEp.coerceAtLeast(0)
        return knownTotal == 0 || item.watchedEpisodes < knownTotal
    }

    /**
     * Newest watch-activity timestamp for [item], or null when neither
     * history nor the item carries a usable one. Future timestamps are
     * clamped to [now] (clock skew must not postpone the reminder by the
     * skew amount), and absurd values are ignored.
     */
    fun lastActivityAt(item: MediaItem, history: List<WatchEvent>, now: Long): Long? {
        // Hunt9 #12: future-dated events are ignored, not clamped to
        // now — clamping re-anchored the baseline to "today" on every
        // sweep and postponed the reminder by the full clock skew.
        val latestEvent = history
            .asSequence()
            .filter { it.itemId == item.id && it.watchedAt in 1..now }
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
        activityOverride: Long? = null,
    ): Long? {
        if (!isEligible(item)) return null
        val activity = activityOverride ?: lastActivityAt(item, history, now) ?: return null
        if (sentForActivityAt != null && sentForActivityAt >= activity) return null
        // Calendar days in local time, then clamp to a reasonable local
        // hour (10:00) so a 03:00 last watch doesn't nudge at 03:00 and
        // DST doesn't shift the wall time (hunt10 L3).
        val zone = java.time.ZoneId.systemDefault()
        val dueDate = java.time.Instant.ofEpochMilli(activity).atZone(zone)
            .plusDays(coerceDays(days).toLong()).toLocalDate()
        return dueDate.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
    }

    /** True when the alarm firing now should post the reminder. */
    fun shouldNotify(
        item: MediaItem,
        history: List<WatchEvent>,
        days: Int,
        now: Long,
        sentForActivityAt: Long?,
        activityOverride: Long? = null,
    ): Boolean {
        val due = dueAt(item, history, days, now, sentForActivityAt, activityOverride) ?: return false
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

    /**
     * Hunt5 D-M3: the armed target per title, persisted. The overdue
     * stagger (now + index minutes) used to live only in the
     * in-memory [armed] cache, so every process death + sweep
     * recomputed it from the new now and pushed the tail titles'
     * alarms back again — with frequent app opens they never fired.
     * Persisting activity+days+target lets a sweep recognise "this
     * exact alarm is already armed" across processes (the
     * PendingIntent existence check keeps it honest after boot /
     * force-stop, when the alarm really is gone).
     */
    private data class PersistedStaleArm(
        val activityAt: Long,
        val days: Int,
        val target: Long,
    )

    private const val ARMED_PREFS = "stale_reminder_armed"
    private const val ARMED_KEY = "arms"

    // Hunt9 #11: persisted-arm read-modify-write is serialised so
    // concurrent sweeps/receivers cannot lose each other's arms.
    private val armsLock = Any()

    private fun loadPersistedArms(context: Context): MutableMap<String, PersistedStaleArm> =
        synchronized(armsLock) { loadPersistedArmsLocked(context) }

    private fun loadPersistedArmsLocked(context: Context): MutableMap<String, PersistedStaleArm> {
        val raw = context.getSharedPreferences(ARMED_PREFS, Context.MODE_PRIVATE)
            .getString(ARMED_KEY, null) ?: return mutableMapOf()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val parts = json.optString(id).split('|')
                    val activity = parts.getOrNull(0)?.toLongOrNull()
                    val days = parts.getOrNull(1)?.toIntOrNull()
                    val target = parts.getOrNull(2)?.toLongOrNull()
                    if (id.isNotBlank() && activity != null && days != null && target != null) {
                        put(id, PersistedStaleArm(activity, days, target))
                    }
                }
            }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun savePersistedArms(context: Context, arms: Map<String, PersistedStaleArm>) {
        synchronized(armsLock) {
        runCatching {
            val json = JSONObject()
            arms.forEach { (id, arm) ->
                json.put(id, "${arm.activityAt}|${arm.days}|${arm.target}")
            }
            context.getSharedPreferences(ARMED_PREFS, Context.MODE_PRIVATE)
                .edit().putString(ARMED_KEY, json.toString()).apply()
        }.onFailure { err -> AppLogger.w("Reminder", "Could not persist stale arms", err) }
        }
    }

    /** Re-check alarm after a permission-off firing (hunt9 #12). */
    fun scheduleRecheck(context: Context, itemId: String, now: Long) {
        arm(context, itemId, now + 6 * 60 * 60_000L)
    }

    /** Anchored baseline for the receiver, mirroring scheduleAll. */
    fun anchoredActivity(
        context: Context, item: MediaItem, history: List<WatchEvent>, now: Long,
    ): Long? {
        val computed = StaleWatchingReminderRules.lastActivityAt(item, history, now)
            ?: return null
        val hasHistory = history.any { it.itemId == item.id && it.watchedAt in 1..now }
        val anchored = loadPersistedArms(context)[item.id]?.activityAt
        return if (!hasHistory && anchored != null && anchored in 1..now) {
            minOf(computed, anchored)
        } else computed
    }

    /**
     * Pure arm-target decision (hunt5 D-M3), split out for tests.
     * [persistedTarget] is the already-armed target for this exact
     * activity+days, or null. Returns null to skip: the alarm is
     * already armed at the persisted target and must not be pushed
     * back. A persisted future target whose PendingIntent vanished
     * (boot/force-stop) is re-armed as-is; an overdue title with no
     * live alarm gets the stagger slot.
     */
    internal fun staleArmTarget(
        due: Long,
        now: Long,
        overdueIndex: Int,
        persistedTarget: Long?,
        pendingIntentExists: Boolean,
    ): Long? = when {
        persistedTarget != null && pendingIntentExists -> null
        persistedTarget != null && persistedTarget > now -> persistedTarget
        due > now -> due
        else -> now + overdueIndex * 60_000L
    }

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
        val liveIds = items.mapTo(HashSet()) { it.id }
        if (!enabled) {
            // Hunt9 #26: one persisted-map load/clear for the whole
            // disabled sweep, not a load+save per title.
            val orphanIds = loadPersistedArms(context).keys.filter { it !in liveIds }
            savePersistedArms(context, emptyMap())
            (items.map { it.id } + orphanIds).forEach {
                cancel(context, it, updatePersisted = false)
            }
            return
        }
        // Drop markers for titles that no longer exist so the device-local
        // map cannot grow without bound across deletes/restores.
        val prunedSent = sent.filterKeys { it in liveIds }
        if (prunedSent.size != sent.size) {
            saveSent(prunedSent)
        }
        // Same for persisted arms (hunt5 D-M5): cancel orphans whose
        // title was deleted instead of leaving them to wake the device.
        val persisted = loadPersistedArms(context)
        persisted.keys.filter { it !in liveIds }.forEach { cancel(context, it) }
        persisted.keys.retainAll(liveIds)

        var overdueIndex = 0
        var persistedDirty = false
        // Hunt9 #26: group history once and precompute each title's
        // activity — the sort selector and dueAt used to rescan the
        // whole history per comparison / per title.
        val historyByItem = history.groupBy { it.itemId }
        fun activityOf(item: MediaItem): Long? {
            val events = historyByItem[item.id].orEmpty()
            val computed = StaleWatchingReminderRules.lastActivityAt(item, events, now)
                ?: return null
            // Hunt9 #12: with no watch history the baseline falls back
            // to updatedAt, which any edit (rating/poster) moves. The
            // persisted arm anchors the first-seen baseline so later
            // edits do not reset the stale clock.
            val hasHistory = events.any { it.watchedAt in 1..now }
            val anchored = persisted[item.id]?.activityAt
            return if (!hasHistory && anchored != null && anchored in 1..now) {
                minOf(computed, anchored)
            } else computed
        }
        val activityById = items.associate { it.id to activityOf(it) }
        // Oldest activity first, so the longest-paused title is reminded
        // first when several are already overdue.
        val ordered = items.sortedBy { activityById[it.id] ?: Long.MAX_VALUE }
        for (item in ordered) {
            val activity = activityById[item.id]
            val due = StaleWatchingReminderRules.dueAt(
                item, historyByItem[item.id].orEmpty(), days, now,
                prunedSent[item.id], activityOverride = activity,
            )
            if (due == null) {
                if (persisted.remove(item.id) != null) persistedDirty = true
                cancel(context, item.id, updatePersisted = false)
                continue
            }
            if (activity == null) continue
            val desired = ArmedStaleReminder(activity, days)
            val persistedArm = persisted[item.id]
                ?.takeIf { it.activityAt == activity && it.days == days }
            val target = staleArmTarget(
                due = due,
                now = now,
                overdueIndex = overdueIndex,
                persistedTarget = persistedArm?.target,
                pendingIntentExists = existingPendingIntent(context, item.id) != null,
            )
            if (target == null) {
                // Already armed at the persisted target in an earlier
                // process: do not push the stagger back (D-M3).
                armed[item.id] = desired
                continue
            }
            if (due <= now && target == now + overdueIndex * 60_000L) overdueIndex++
            if (arm(context, item.id, target)) {
                armed[item.id] = desired
                val entry = PersistedStaleArm(activity, days, target)
                if (persisted[item.id] != entry) {
                    persisted[item.id] = entry
                    persistedDirty = true
                }
            } else {
                // Hunt5 D-L1: a failed arm must not be cached/persisted
                // as armed — the next sweep retries instead of skipping.
                armed.remove(item.id)
                if (persisted.remove(item.id) != null) persistedDirty = true
            }
        }
        if (persistedDirty) savePersistedArms(context, persisted)
    }

    /** Cancels one title's stale-reminder alarm, if any. */
    fun cancel(context: Context, itemId: String) {
        cancel(context, itemId, updatePersisted = true)
    }

    private fun cancel(context: Context, itemId: String, updatePersisted: Boolean) {
        armed.remove(itemId)
        if (updatePersisted) {
            val persisted = loadPersistedArms(context)
            if (persisted.remove(itemId) != null) {
                savePersistedArms(context, persisted)
            }
        }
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

    /** True only when an alarm was actually armed (hunt5 D-L1). */
    private fun arm(context: Context, itemId: String, target: Long): Boolean {
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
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
        return try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
            true
        } catch (e: SecurityException) {
            // Some OEM builds gate even inexact alarms; degrade to a plain
            // alarm rather than losing the reminder entirely.
            runCatching { alarmManager.set(AlarmManager.RTC_WAKEUP, target, pending) }
                .onFailure { err ->
                    AppLogger.w("Reminder", "Could not arm stale reminder for $itemId", err)
                }
                .isSuccess
        } catch (e: Exception) {
            AppLogger.w("Reminder", "Could not arm stale reminder for $itemId", e)
            false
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

    /**
     * Alarm request code, distinct from the airing reminder's. The
     * notification id and tap PendingIntent use the namespaced helpers in
     * ReminderNotification.kt instead.
     */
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
        val mute = intent.getBooleanExtra(EXTRA_MUTE, false)
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                if (mute) muteTitle(appContext, id) else handle(appContext, id)
            } catch (err: Throwable) {
                AppLogger.w("Reminder", "Failed to handle stale reminder for $id", err)
            } finally {
                pending.finish()
            }
        }.start()
    }

    /** "Don't remind me about this title": mute its notifications,
     *  cancel the stale alarm and dismiss the posted reminder. */
    private fun muteTitle(context: Context, id: String) {
        val repo = SerieeRepository.shared(context)
        repo.updateItems { items ->
            items.map { if (it.id == id) it.copy(notificationsMuted = true) else it }
        }
        StaleWatchingReminderScheduler.cancel(context, id)
        // Hunt9 #11: muting also cancels the airing alarm + snooze.
        ReminderScheduler.cancelReminder(context, id)
        NotificationManagerCompat.from(context)
            .cancel(
                reminderNotificationTag(REMINDER_NS_STALE, id),
                reminderNotificationId(REMINDER_NS_STALE, id),
            )
        ReminderScheduler.cancelReminder(context, id)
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
        val anchored = StaleWatchingReminderScheduler.anchoredActivity(context, item, history, now)
        if (!StaleWatchingReminderRules.shouldNotify(item, history, days, now, sent[id], anchored)) {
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
        val activity = anchored ?: return
        if (notify(context, item, history, now)) {
            // Consume the one reminder for this stale period only once it
            // actually posted; a permission-off firing stays deliverable.
            repo.saveStaleWatchingReminderSent(sent + (id to activity))
        } else {
            // Hunt9 #12: permission-off firing used to consume the
            // alarm with no re-arm until app open/boot. Re-check in
            // 6 h so granting permission in Settings still delivers.
            StaleWatchingReminderScheduler.scheduleRecheck(context, id, now)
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

        val tapPending = reminderTapPendingIntent(context, REMINDER_NS_STALE, item.id)
        val pausedDays = StaleWatchingReminderRules.daysSinceActivity(item, history, now)
        // Issue #178 pattern: while the app lock is on, the posted content
        // is generic and VISIBILITY_SECRET — no title on the lockscreen.
        val content = reminderNotificationContent(
            context,
            reminderRedactionRequired(context),
            title = context.getString(R.string.stale_reminder_title, item.title),
            text = context.resources.getQuantityString(
                R.plurals.stale_reminder_body_plural,
                pausedDays,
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
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.text))
            .setGroup(REMINDER_GROUP)
            .setVisibility(content.visibility)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(tapPending)
            .addAction(
                0,
                context.getString(R.string.stale_reminder_mute_action),
                mutePendingIntent(context, item.id)
            )
            .build()
        return try {
            manager.notify(
                reminderNotificationTag(REMINDER_NS_STALE, item.id),
                reminderNotificationId(REMINDER_NS_STALE, item.id),
                notification,
            )
            true
        } catch (e: SecurityException) {
            false
        }
    }

    private fun mutePendingIntent(context: Context, itemId: String): PendingIntent {
        val intent = Intent(context, StaleWatchingReminderReceiver::class.java).apply {
            data = Uri.parse("seriee://stale-reminder/mute/${Uri.encode(itemId)}")
            putExtra(EXTRA_ID, itemId)
            putExtra(EXTRA_MUTE, true)
        }
        return PendingIntent.getBroadcast(
            context,
            "stale-mute:$itemId".hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val EXTRA_ID = "extra_stale_media_id"
        const val EXTRA_MUTE = "extra_stale_mute"
    }
}
