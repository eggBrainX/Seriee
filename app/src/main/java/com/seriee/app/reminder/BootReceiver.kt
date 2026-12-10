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
 * Both actions are protected system broadcasts, so the receiver can stay
 * non-exported in the manifest.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                val repo = SerieeRepository(appContext)
                repo.loadItems().forEach { item ->
                    if (item.reminderEnabled) {
                        ReminderScheduler.scheduleReminder(appContext, item)
                    }
                }
                // Re-arms the shared daily refresh alarm and re-renders any
                // placed widgets with current data.
                SerieeWidgetProvider.notifyChanged(appContext)
            } catch (err: Throwable) {
                AppLogger.w("Reminder", "Failed to reschedule after boot/update", err)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
