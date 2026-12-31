package com.seriee.app.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchStatus
import com.seriee.app.debug.AppLogger
import com.seriee.app.ui.findActivity
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/** The single future timestamp an item's alarm should use, if any. */
internal fun reminderTarget(item: MediaItem, now: Long): Long? {
    if (item.status == WatchStatus.ComingSoon) {
        // Only an exact schedule has an instant to remind at;
        // month-year/TBA never arm an alarm.
        val release = com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
            ?.takeIf { it > now } ?: return null
        val moment = com.seriee.app.data.OngoingSeasonRules.reminderMoment(
            item.reminderTiming, release, java.time.ZoneId.systemDefault()
        )
        return if (moment > now) moment else release
    }
    // Per-season ongoing target: projected weekly chain of the reminder
    // season (a past premiere date never wins), shifted by timing.
    return com.seriee.app.data.OngoingSeasonRules.reminderTarget(
        item, now, java.time.ZoneId.systemDefault()
    ) ?: com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
        ?.takeIf { it > now }
}

object ReminderScheduler {
    const val CHANNEL_ID = "seriee_reminders"

    /**
     * What the currently armed alarm for an item looks like. Re-arming an
     * unchanged reminder (every app open used to cancel + re-set every
     * alarm on the main thread) is skipped when the desired state matches
     * and the PendingIntent still exists — the existence check keeps this
     * honest after a force-stop, which cancels alarms and PendingIntents
     * behind our back. Exactness is part of the state so granting the
     * exact-alarm permission re-arms with the stronger alarm type.
     */
    private data class ArmedReminder(
        val target: Long,
        val title: String,
        val type: String,
        val episode: Int?,
        val exact: Boolean,
        val season: Int? = null,
        val timing: String = "",
        // Hunt9 #9: local-time targets (MorningOf/DayBefore/weekly)
        // are zone-dependent; a zone change must not hit the cache.
        val zoneId: String = "",
    )

    private val armedReminders = ConcurrentHashMap<String, ArmedReminder>()

    /** Serializes check-then-arm/cancel per process (hunt10 M3). */
    private val scheduleLock = Any()

    // Batched persisted-armed writes (hunt10 M9): sweeps mark dirty and
    // flush once instead of read-copy-write of the whole set per title.
    private var armedBatchDepth = 0
    private var armedBatchDirty = false
    private val armedBatchIds = mutableSetOf<String>()
    private var armedBatchLoaded = false

    fun <T> withArmedBatch(context: Context, block: () -> T): T {
        synchronized(scheduleLock) {
            if (armedBatchDepth == 0) {
                armedBatchIds.clear(); armedBatchIds += persistedArmedIds(context)
                armedBatchLoaded = true; armedBatchDirty = false
            }
            armedBatchDepth++
        }
        try { return block() } finally {
            synchronized(scheduleLock) {
                armedBatchDepth--
                if (armedBatchDepth == 0 && armedBatchDirty) {
                    runCatching {
                        context.getSharedPreferences(ARMED_PREFS, Context.MODE_PRIVATE)
                            .edit().putStringSet(ARMED_KEY, armedBatchIds.toSet()).apply()
                    }
                    armedBatchDirty = false
                }
            }
        }
    }

    /**
     * Hunt5 D-M5: ids with an armed alarm, persisted so a boot /
     * permission-change sweep can cancel alarms whose title was
     * deleted (and is therefore unreachable from the library list).
     * Device-local bookkeeping only; the alarm itself is the truth.
     */
    private const val ARMED_PREFS = "reminder_armed_ids"
    private const val ARMED_KEY = "ids"

    private fun persistedArmedIds(context: Context): MutableSet<String> =
        runCatching {
            context.getSharedPreferences(ARMED_PREFS, Context.MODE_PRIVATE)
                .getStringSet(ARMED_KEY, emptySet())?.toMutableSet() ?: mutableSetOf()
        }.getOrDefault(mutableSetOf())

    private val persistLock = Any()

    private fun persistArmedId(context: Context, itemId: String, armed: Boolean) {
        synchronized(scheduleLock) {
            if (armedBatchDepth > 0 && armedBatchLoaded) {
                val changed = if (armed) armedBatchIds.add(itemId) else armedBatchIds.remove(itemId)
                if (changed) armedBatchDirty = true
                return
            }
        }
        // Hunt9 #11: concurrent boot/main/widget threads read-modify-
        // wrote the whole set and lost each other's ids.
        synchronized(persistLock) {
        runCatching {
            synchronized(scheduleLock) {
                val ids = persistedArmedIds(context)
                val changed = if (armed) ids.add(itemId) else ids.remove(itemId)
                if (changed) {
                    context.getSharedPreferences(ARMED_PREFS, Context.MODE_PRIVATE)
                        .edit().putStringSet(ARMED_KEY, ids).apply()
                }
            }
        }.onFailure { err -> AppLogger.w("Reminder", "Could not persist armed ids", err) }
        }
    }

    /**
     * Cancels alarms for persisted ids that are no longer in the
     * library (hunt5 D-M5). Call from full sweeps (boot, exact-alarm
     * permission change) with the live id set.
     */
    fun cancelOrphanedReminders(context: Context, liveIds: Set<String>) {
        persistedArmedIds(context)
            .filter { it !in liveIds }
            .forEach { cancelReminder(context, it) }
    }

    /**
     * Hunt5 D-M4: the one-shot alarm for [itemId] has fired, so its
     * armed-cache entry is stale the moment the receiver runs. The
     * fired PendingIntent still exists, and without this a later
     * sweep computing the same target would skip re-arming an alarm
     * that was already consumed (early fire + clock moving back).
     * Mirrors the stale reminder's invalidate-on-fire.
     */
    fun onReminderFired(context: Context, itemId: String) {
        armedReminders.remove(itemId)
        persistArmedId(context, itemId, armed = false)
    }

    @Volatile
    private var channelEnsured = false

    /** True when the OS allows exact alarms (always true before Android 12). */
    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return true
        return am.canScheduleExactAlarms()
    }

    /** Opens the system screen where the user can allow exact alarms. */
    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            AppLogger.w("Reminder", "Could not open exact alarm settings", err)
        }
    }

    /** True when notifications can actually be shown for this app. */
    fun notificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * Opens the system per-app notification settings. The runtime
     * permission itself is asked only once in-app (standing rule), so a
     * user who declined early and enables a reminder later gets this
     * settings path instead of a re-prompt (issue #290).
     */
    fun openNotificationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            AppLogger.w("Reminder", "Could not open notification settings", err)
        }
    }

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = context.getString(R.string.notification_channel_name)
            val descriptionText = context.getString(R.string.notification_channel_desc)
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableVibration(true)
            }
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun scheduleReminder(context: Context, item: MediaItem) {
        synchronized(scheduleLock) { scheduleReminderLocked(context, item) }
    }

    private fun scheduleReminderLocked(context: Context, item: MediaItem) {
        // Vetro P2a: a muted title never gets an alarm, even if reminders
        // are on. The same goes for reminder-disabled, completed and
        // dropped titles: cancel any stale alarm instead of silently
        // returning, so every call site (restore, status change, import)
        // stays consistent even when the item's flags flipped since the
        // alarm was armed.
        if (item.notificationsMuted || !item.reminderEnabled ||
            item.status == WatchStatus.Completed || item.status == WatchStatus.Dropped
        ) {
            cancelReminder(context, item.id)
            return
        }
        val target = reminderTarget(item, System.currentTimeMillis())
        if (target == null) {
            // No future air/release date: drop any stale alarm so a source
            // that reports "finished" cannot leave one behind.
            cancelReminder(context, item.id)
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        val episode = if (item.status != WatchStatus.ComingSoon) item.nextEpisode else null
        val seasonNo = if (item.status != WatchStatus.ComingSoon) {
            com.seriee.app.data.OngoingSeasonRules.reminderSeason(item)?.number
        } else null
        val desired = ArmedReminder(target, item.title, item.type.name, episode, exact, seasonNo, item.reminderTiming.name, java.time.ZoneId.systemDefault().id)
        if (armedReminders[item.id] == desired &&
            existingReminderPendingIntent(context, item.id) != null
        ) {
            // Already armed exactly like this in this process; the
            // cancel + setExact binder round-trips would change nothing.
            return
        }

        if (!channelEnsured) {
            createNotificationChannel(context)
            channelEnsured = true
        }
        // Drop legacy alarm armings so an upgrade cannot leave a duplicate
        // behind: the pre-data-URI arming, and the data-qualified arming
        // under the old bare-hash request code (the request code is now
        // namespaced, so setExact would no longer replace that alarm).
        // A changed alarm also drops its previous arming first; a first
        // arming in this process relies on setExact replacing any alarm
        // with the same PendingIntent identity atomically.
        if (armedReminders.containsKey(item.id)) {
            cancelPending(
                context,
                alarmManager,
                Intent(context, ReminderReceiver::class.java).apply { data = reminderUri(item.id) },
                reminderAlarmRequestCode(REMINDER_NS_AIRING, item.id),
            )
        }
        cancelPending(
            context,
            alarmManager,
            Intent(context, ReminderReceiver::class.java).apply { data = reminderUri(item.id) },
            item.id.hashCode(),
        )
        cancelPending(
            context,
            alarmManager,
            Intent(context, ReminderReceiver::class.java),
            item.id.hashCode(),
        )
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            data = reminderUri(item.id)
            putExtra(ReminderReceiver.EXTRA_ID, item.id)
            putExtra(ReminderReceiver.EXTRA_TITLE, item.title)
            putExtra(ReminderReceiver.EXTRA_TYPE, item.type.name)
            if (episode != null) {
                putExtra(ReminderReceiver.EXTRA_EPISODE, episode)
            }
            if (seasonNo != null) {
                putExtra(ReminderReceiver.EXTRA_SEASON, seasonNo)
            }
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminderAlarmRequestCode(REMINDER_NS_AIRING, item.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (exact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
            }
            armedReminders[item.id] = desired
            persistArmedId(context, item.id, armed = true)
        } catch (e: SecurityException) {
            // Hunt5 D-L1: the plain-alarm fallback can throw too (OEM
            // gating). Only cache/persist when an alarm really armed;
            // otherwise the next sweep must retry, not skip on a
            // cache entry for an alarm that does not exist.
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, target, pendingIntent)
            }.onSuccess {
                armedReminders[item.id] = desired.copy(exact = false)
                persistArmedId(context, item.id, armed = true)
            }.onFailure { err ->
                armedReminders.remove(item.id)
                AppLogger.w("Reminder", "Could not arm reminder for ${item.id}", err)
            }
        } catch (e: Exception) {
            armedReminders.remove(item.id)
            AppLogger.w("Reminder", "Could not arm reminder for ${item.id}", e)
        }
    }

    /** One-shot re-notify alarm for a snoozed reminder. */
    fun scheduleSnooze(context: Context, itemId: String, episode: Int, season: Int, delayMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            data = Uri.parse("seriee://reminder/snoozed/${Uri.encode(itemId)}")
            putExtra(ReminderReceiver.EXTRA_ID, itemId)
            putExtra(ReminderReceiver.EXTRA_EPISODE, episode)
            putExtra(ReminderReceiver.EXTRA_SEASON, season)
            putExtra(ReminderReceiver.EXTRA_SNOOZED_REFIRE, true)
        }
        val pending = PendingIntent.getBroadcast(
            context, ("snoozed:$itemId").hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = System.currentTimeMillis() + delayMs
        runCatching {
            if (canScheduleExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }.recoverCatching {
            // OEM gating of exact/while-idle (hunt10 M2): plain alarm
            // fallback like the main path, never lose the snooze silently.
            alarmManager.set(AlarmManager.RTC_WAKEUP, at, pending)
        }.onFailure { err -> AppLogger.w("Reminder", "Could not snooze reminder", err) }
    }

    private fun existingReminderPendingIntent(context: Context, itemId: String): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            reminderAlarmRequestCode(REMINDER_NS_AIRING, itemId),
            Intent(context, ReminderReceiver::class.java).apply { data = reminderUri(itemId) },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )

    fun cancelReminder(context: Context, itemId: String) {
        synchronized(scheduleLock) { cancelReminderLocked(context, itemId) }
    }

    private fun cancelReminderLocked(context: Context, itemId: String) {
        armedReminders.remove(itemId)
        persistArmedId(context, itemId, armed = false)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        // Cancel the current alarm plus both legacy armings (data-qualified
        // under the old bare-hash request code, and pre-data-URI), so
        // upgrades don't leave stale alarms.
        cancelPending(
            context,
            alarmManager,
            Intent(context, ReminderReceiver::class.java).apply { data = reminderUri(itemId) },
            reminderAlarmRequestCode(REMINDER_NS_AIRING, itemId),
        )
        cancelPending(
            context,
            alarmManager,
            Intent(context, ReminderReceiver::class.java).apply { data = reminderUri(itemId) },
            itemId.hashCode(),
        )
        cancelPending(
            context,
            alarmManager,
            Intent(context, ReminderReceiver::class.java),
            itemId.hashCode(),
        )
        // Hunt9 #10: cancelling a reminder also cancels its snooze
        // alarm, or a muted/deleted title still wakes the device.
        cancelPending(
            context,
            alarmManager,
            Intent(context, ReminderReceiver::class.java).apply {
                data = Uri.parse("seriee://reminder/snoozed/${Uri.encode(itemId)}")
            },
            ("snoozed:$itemId").hashCode(),
        )
    }

    private fun cancelPending(
        context: Context,
        alarmManager: AlarmManager,
        intent: Intent,
        requestCode: Int,
    ) {
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    /** Unique per-item data URI so two items can never share a PendingIntent. */
    private fun reminderUri(itemId: String): Uri =
        Uri.parse("seriee://reminder/item/${Uri.encode(itemId)}")

    /** Returns true only when the notification was actually posted (issue #363). */
    fun sendImmediateNotification(context: Context, title: String, message: String, itemId: String): Boolean {
        createNotificationChannel(context)
        val tapPending = reminderTapPendingIntent(context, REMINDER_NS_AIRING, itemId)

        // Issue #178: redact title/message while the app lock is on.
        val content = reminderNotificationContent(
            context,
            reminderRedactionRequired(context),
            title = context.getString(R.string.reminder_title_prefix, title),
            text = message,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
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
            .build()

        val manager = NotificationManagerCompat.from(context)
        // Permission denied / notifications off / channel blocked: the
        // post would silently drop, so report failure instead of success.
        if (!manager.areNotificationsEnabled()) return false
        val channel = manager.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false
        return try {
            manager.notify(
                reminderNotificationTag(REMINDER_NS_AIRING, itemId),
                reminderNotificationId(REMINDER_NS_AIRING, itemId), notification,
            )
            true
        } catch (e: SecurityException) {
            // Permission revoked between the check and the post.
            false
        }
    }

    /**
     * SimpleDateFormat construction parses the pattern and clones locale
     * symbols, and these formatters run inside card/detail composition.
     * Cache one per pattern per thread (SimpleDateFormat is not
     * thread-safe), rebuilt when the default locale or timezone changes.
     */
    private val formatters =
        ThreadLocal<MutableMap<String, Triple<Locale, String, SimpleDateFormat>>>()

    private fun formatter(pattern: String): SimpleDateFormat {
        val locale = Locale.getDefault()
        // SimpleDateFormat captures the default zone at construction, so
        // the cache key must include it: travelling across timezones (or
        // a test setting Asia/Jakarta) must not reuse a stale-zone format.
        val zoneId = TimeZone.getDefault().id
        val map = formatters.get()
            ?: mutableMapOf<String, Triple<Locale, String, SimpleDateFormat>>()
                .also { formatters.set(it) }
        val cached = map[pattern]
        if (cached != null && cached.first == locale && cached.second == zoneId) {
            return cached.third
        }
        return SimpleDateFormat(pattern, locale).also { map[pattern] = Triple(locale, zoneId, it) }
    }

    /**
     * Schedule label at its real precision: exact date, "Mar 2027"
     * for month-year, "2027 • TBA" / "TBA" when no day is known.
     * Month-year formats a month name only — no day is invented.
     */
    fun formatSchedule(
        context: Context,
        schedule: com.seriee.app.data.ReleaseSchedule,
    ): String = when (schedule.precision) {
        com.seriee.app.data.SchedulePrecision.Exact ->
            if (schedule.releaseDate != null) {
                formatReleaseDate(context, schedule.releaseDate)
            } else {
                context.getString(R.string.schedule_tba_label)
            }
        com.seriee.app.data.SchedulePrecision.MonthYear -> {
            // Hunt9 #27: never format year 0 for a year-less schedule.
            val year = schedule.year
                ?: return context.getString(R.string.schedule_tba_label)
            val cal = java.util.Calendar.getInstance()
            cal.clear()
            cal.set(java.util.Calendar.YEAR, year)
            cal.set(java.util.Calendar.MONTH, (schedule.month ?: 1) - 1)
            formatter("MMM yyyy").format(cal.time)
        }
        com.seriee.app.data.SchedulePrecision.Tba ->
            schedule.year?.let {
                context.getString(R.string.schedule_tba_year_label, it)
            } ?: context.getString(R.string.schedule_tba_label)
    }

    fun formatScheduleLabel(context: Context, item: MediaItem): String =
        formatSchedule(context, com.seriee.app.data.ReleaseSchedules.of(item))

    /**
     * "Release date found" notification after a refetch installs an
     * exact date (and its reminder). Reuses the reminder channel,
     * tap intent and app-lock redaction.
     */
    fun notifyScheduleFound(context: Context, item: MediaItem): Boolean =
        sendImmediateNotification(
            context,
            item.title,
            context.getString(
                R.string.schedule_found_notification,
                formatScheduleLabel(context, item),
            ),
            item.id,
        )

    fun formatReleaseDate(context: Context, ts: Long?): String {
        if (ts == null || ts <= 0) return context.getString(R.string.date_not_set)
        return formatter("EEEE, dd MMM yyyy • HH:mm").format(ts)
    }

    fun formatShortDate(context: Context, ts: Long?): String {
        if (ts == null || ts <= 0) return ""
        return formatter("dd MMM yyyy").format(ts)
    }

    /** Same as [formatShortDate] but with a time component ("dd MMM yyyy, HH:mm"). */
    fun formatShortDateTime(context: Context, ts: Long?): String {
        if (ts == null || ts <= 0) return ""
        return formatter("dd MMM yyyy, HH:mm").format(ts)
    }

    /** "dd MMM HH:mm" — the card/widget suffix shape (no year). */
    fun formatShortDateSuffix(context: Context, ts: Long?): String {
        if (ts == null || ts <= 0) return ""
        return formatter("dd MMM HH:mm").format(ts)
    }

    fun timeUntilRelease(
        context: Context,
        ts: Long?,
        now: Long = System.currentTimeMillis()
    ): String {
        if (ts == null || ts <= 0) return context.getString(R.string.no_schedule)
        val diff = ts - now
        if (diff <= 0) return context.getString(R.string.already_aired)
        val minutes = CountdownRules.minutesFloor(now, ts)
        val hours = CountdownRules.hoursFloor(now, ts)
        val days = CountdownRules.daysCeil(now, ts)

        return when {
            days > 0 -> context.resources.getQuantityString(
                R.plurals.airs_in_days_plural, days, days
            )
            hours > 0 -> context.getString(R.string.airs_in_hours, hours)
            minutes > 0 -> context.getString(R.string.airs_in_minutes, minutes)
            else -> context.getString(R.string.airs_soon)
        }
    }

    fun daysUntilRelease(ts: Long?, now: Long = System.currentTimeMillis()): Int =
        CountdownRules.daysCeil(now, ts)

    fun countdownShortBadge(
        context: Context,
        ts: Long?,
        now: Long = System.currentTimeMillis()
    ): String {
        if (ts == null || ts <= 0) return context.getString(R.string.badge_soon)
        val diff = ts - now
        if (diff <= 0) return context.getString(R.string.badge_today)
        val days = CountdownRules.daysCeil(now, ts)
        return when {
            days > 0 -> context.getString(R.string.badge_d_days, days)
            else -> {
                val hours = CountdownRules.hoursFloor(now, ts).coerceAtLeast(1)
                context.getString(R.string.badge_hours_left, hours)
            }
        }
    }

    fun countdownBadgeText(
        context: Context,
        ts: Long?,
        now: Long = System.currentTimeMillis()
    ): String {
        if (ts == null || ts <= 0) return context.getString(R.string.status_coming_soon)
        val diff = ts - now
        if (diff <= 0) return context.getString(R.string.countdown_today)
        val days = CountdownRules.daysCeil(now, ts)
        val hours = CountdownRules.hoursFloor(now, ts)
        return when {
            days > 1 -> context.getString(R.string.countdown_days, days)
            days == 1 -> context.getString(R.string.countdown_one_day)
            hours > 0 -> context.getString(R.string.countdown_hours, hours)
            else -> context.getString(R.string.countdown_under_hour)
        }
    }

    fun countdownDetailedText(
        context: Context,
        ts: Long?,
        now: Long = System.currentTimeMillis()
    ): String {
        if (ts == null || ts <= 0) return context.getString(R.string.schedule_not_set)
        val diff = ts - now
        if (diff <= 0) return context.getString(R.string.released_today)
        val totalHours = CountdownRules.hoursFloor(now, ts)
        val days = CountdownRules.daysCeil(now, ts)
        val remainingHours = totalHours % 24
        val minutes = ((diff / (60 * 1000)) % 60).toInt()

        return when {
            days > 0 -> if (remainingHours > 0) context.getString(R.string.detailed_days_hours, days, remainingHours)
            else context.getString(R.string.detailed_days, days)
            totalHours > 0 -> context.getString(R.string.detailed_hours_minutes, totalHours, minutes)
            else -> context.getString(R.string.detailed_minutes, minutes)
        }
    }

    fun showDateTimePicker(
        context: Context,
        initialDate: Long? = null,
        onDateTimeSelected: (Long) -> Unit
    ) {
        val activity = context.findActivity() ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        val cal = java.util.Calendar.getInstance()
        if (initialDate != null && initialDate > 0) {
            cal.timeInMillis = initialDate
        } else {
            cal.add(java.util.Calendar.DAY_OF_YEAR, 3)
            cal.set(java.util.Calendar.HOUR_OF_DAY, 19)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
        }

        val datePicker = android.app.DatePickerDialog(
            activity,
            { _, year, month, dayOfMonth ->
                if (activity.isFinishing || activity.isDestroyed) return@DatePickerDialog
                cal.set(java.util.Calendar.YEAR, year)
                cal.set(java.util.Calendar.MONTH, month)
                cal.set(java.util.Calendar.DAY_OF_MONTH, dayOfMonth)

                val timePicker = android.app.TimePickerDialog(
                    activity,
                    { _, hourOfDay, minute ->
                        cal.set(java.util.Calendar.HOUR_OF_DAY, hourOfDay)
                        cal.set(java.util.Calendar.MINUTE, minute)
                        cal.set(java.util.Calendar.SECOND, 0)
                        cal.set(java.util.Calendar.MILLISECOND, 0)
                        onDateTimeSelected(cal.timeInMillis)
                    },
                    cal.get(java.util.Calendar.HOUR_OF_DAY),
                    cal.get(java.util.Calendar.MINUTE),
                    true
                )
                timePicker.setTitle(activity.getString(R.string.pick_airing_time))
                runCatching { timePicker.show() }
            },
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH),
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
        datePicker.setTitle(activity.getString(R.string.pick_release_date_title))
        runCatching { datePicker.show() }
    }
}
