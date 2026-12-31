package com.seriee.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.seriee.app.data.SerieeRepository
import com.seriee.app.debug.AppLogger
import com.seriee.app.widget.SerieeWidgetProvider

/**
 * Re-arms reminder alarms and the daily widget refresh after a reboot or
 * an app update (issue #152). AlarmManager alarms do not survive either,
 * and without this they only came back when the user next opened the app —
 * reboot in the morning, don't open Seriee before air time, and the
 * notification never fired while widgets froze on yesterday's data.
 *
 * Also re-arms reminders when the exact-alarm permission state changes
 * (issue #287): granting it in Settings upgrades inexact fallbacks to
 * exact alarms without waiting for the next app open, and the
 * scheduler's armed-state cache treats exactness as part of the state,
 * so the sweep re-arms exactly the alarms whose strength changed.
 *
 * All actions are protected system broadcasts, so the receiver can stay
 * non-exported in the manifest.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Hunt9 #9: timezone / clock changes re-arm too — MorningOf /
        // DayBefore targets and weekly projections are computed in
        // local time, so travelling must not keep the old zone's
        // absolute instant until the next app open.
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            intent.action != ACTION_EXACT_ALARM_PERMISSION_CHANGED &&
            intent.action != Intent.ACTION_TIMEZONE_CHANGED &&
            intent.action != Intent.ACTION_TIME_CHANGED
        ) {
            return
        }
        // Catch-up notices only after boot/update: re-running them on
        // an exact-alarm-permission or timezone change re-notified
        // episodes the user was already told about (hunt9 #1).
        val catchUp = intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                val repo = SerieeRepository.shared(appContext)
                // Widget refresh first (hunt10 M9): a long sweep must not
                // starve the home screen if the process is killed midway.
                runCatching { SerieeWidgetProvider.notifyChanged(appContext) }
                val items = repo.loadItems()
                // Hunt5 D-M5: sweep EVERY title, not only reminder-
                // enabled ones. On the exact-alarm-permission path old
                // alarms are still alive, and scheduleReminder cancels
                // muted/disabled/completed/dropped titles itself —
                // skipping them left orphan alarms waking the device.
                // Deleted titles are unreachable from the list, so
                // cancel their persisted armed ids explicitly.
                val now = System.currentTimeMillis()
                ReminderScheduler.withArmedBatch(appContext) {
                items.forEach { item ->
                    ReminderScheduler.scheduleReminder(appContext, item)
                    // Catch-up: an episode that aired while the device was
                    // off (or the alarm was missed) still gets one notice,
                    // and the weekly chain above is already re-armed.
                    if (catchUp && item.reminderEnabled && !item.notificationsMuted &&
                        com.seriee.app.data.OngoingSeasonRules.missedEpisode(item, now)
                    ) {
                        val season = com.seriee.app.data.OngoingSeasonRules.reminderSeason(item)
                        val key = "${item.id}:${season?.number}:${item.nextEpisode}:${item.lastAiredEpisode}"
                        // Hunt9 #1: one marker PER title/episode, not a
                        // single global slot every title overwrote.
                        // Send first, then commit the marker: a kill in
                        // between can duplicate one notice, never lose it.
                        val prefs = appContext.getSharedPreferences("reminder_catchup", Context.MODE_PRIVATE)
                        val seen = prefs.getStringSet("seen", emptySet())?.toMutableSet()
                            ?: mutableSetOf()
                        // Migrate the old single-slot marker.
                        prefs.getString("last", null)?.let { seen += it }
                        if (key !in seen) {
                            val posted = ReminderScheduler.sendImmediateNotification(
                                appContext, item.title,
                                appContext.getString(com.seriee.app.R.string.reminder_catchup_body, item.title),
                                item.id,
                            )
                            if (posted) {
                                seen += key
                                // Bound growth: keep the newest markers
                                // for live titles only.
                                val live = items.mapTo(HashSet()) { it.id }
                                val pruned = seen.filter { marker ->
                                    marker.substringBefore(':') in live
                                }.takeLast(500).toSet()
                                prefs.edit().putStringSet("seen", pruned)
                                    .remove("last").commit()
                            }
                        }
                    }
                }
                ReminderScheduler.cancelOrphanedReminders(
                    appContext, items.mapTo(HashSet()) { it.id },
                )
                }
                // Stale continue-watching alarms (#432) do not survive
                // reboot/update either; re-arm from stored history.
                StaleWatchingReminderScheduler.scheduleAll(
                    appContext, items, repo.loadHistory(),
                    enabled = repo.loadStaleWatchingReminderEnabled(),
                    days = repo.loadStaleWatchingReminderDays(),
                    sent = repo.loadStaleWatchingReminderSent(),
                    saveSent = repo::saveStaleWatchingReminderSent,
                )
                // AI scheduled checks re-arm after reboot/update too.
                AiScheduledAlarm.scheduleAll(appContext, repo.loadAiScheduledTasks())
                // Re-arms the shared daily refresh alarm and re-renders any
                // placed widgets with current data.
                SerieeWidgetProvider.notifyChanged(appContext)
                // Daily Coming Soon check alarm does not survive
                // reboot/update either (hunt9 #16).
                ComingSoonPeriodicScheduler.sync(appContext)
            } catch (err: Throwable) {
                AppLogger.w("Reminder", "Failed to reschedule after boot/update", err)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/**
 * `AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`
 * (API 31+), spelled out so the receiver and manifest can reference it
 * without an API-level guard at the call site.
 */
const val ACTION_EXACT_ALARM_PERMISSION_CHANGED =
    "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
