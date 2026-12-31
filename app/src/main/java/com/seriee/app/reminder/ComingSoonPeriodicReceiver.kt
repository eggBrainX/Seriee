package com.seriee.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.seriee.app.data.ComingSoonRefetcher
import com.seriee.app.data.DataSaverPolicy
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.ReleaseSchedules
import com.seriee.app.data.ScheduleFetcher
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.UnmeteredNetwork
import com.seriee.app.debug.AppLogger
import kotlinx.coroutines.runBlocking

/**
 * Daily background Coming Soon date check (hunt9 #16). The periodic
 * toggle used to run only on app open, so with the app unopened
 * dates were never found and no notification fired. An inexact
 * daily alarm now runs the same refetch the ViewModel runs on open,
 * respecting the toggle and Data Saver, then re-arms itself.
 */
object ComingSoonPeriodicScheduler {
    private const val REQUEST_CODE = 7311
    private const val INTERVAL_MS = 24L * 60 * 60 * 1000

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ComingSoonPeriodicReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Arm (or cancel) the daily alarm to match the stored toggle. */
    fun sync(context: Context) {
        val appContext = context.applicationContext
        val alarm = appContext.getSystemService(AlarmManager::class.java) ?: return
        val enabled = runCatching {
            SerieeRepository.shared(appContext).loadComingSoonPeriodicCheck()
        }.getOrDefault(false)
        if (!enabled) {
            alarm.cancel(pendingIntent(appContext))
            return
        }
        // Inexact window: no exact-alarm permission needed for a
        // once-a-day date check.
        alarm.setWindow(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + INTERVAL_MS,
            60L * 60 * 1000,
            pendingIntent(appContext),
        )
    }
}

class ComingSoonPeriodicReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                runCheck(appContext)
            } catch (err: Throwable) {
                AppLogger.w("Reminder", "Periodic Coming Soon check failed", err)
            } finally {
                // Always re-arm while the toggle stays on.
                ComingSoonPeriodicScheduler.sync(appContext)
                pending.finish()
            }
        }.start()
    }

    private fun runCheck(context: Context) {
        val repo = SerieeRepository.shared(context)
        if (!repo.loadComingSoonPeriodicCheck()) return
        UnmeteredNetwork.ensureRegistered(context)
        if (!DataSaverPolicy.backgroundRefreshAllowed(
                repo.loadDataSaver(),
                UnmeteredNetwork.unmetered.value,
            )
        ) return
        val now = System.currentTimeMillis()
        val candidates = ReleaseSchedules.comingSoon(repo.loadItems())
            .filter { ReleaseSchedules.needsRefetch(it) }
            .filter { ReleaseSchedules.periodicDue(it, now) }
        if (candidates.isEmpty()) return
        val metadataRepo = MetadataRepository()
        val refetcher = ComingSoonRefetcher(fetch = { item ->
            ScheduleFetcher.fetch(
                item, metadataRepo,
                tmdbKey = repo.loadTmdbKey().ifBlank { null },
                omdbKey = repo.loadOmdbKey().ifBlank { null },
            )
        })
        val outcome = runBlocking {
            refetcher.refetch(
                candidates = candidates,
                currentItems = { repo.loadItems() },
            )
        }
        val outcomeById = outcome.items.associateBy { it.id }
        val (merged, _) = repo.updateItems { current ->
            current.map { cur ->
                val updated = outcomeById[cur.id]
                if (updated == null || updated == cur) {
                    cur
                } else {
                    val scheduleChanged =
                        cur.schedulePrecision != updated.schedulePrecision ||
                            cur.releaseDate != updated.releaseDate ||
                            cur.releaseYear != updated.releaseYear ||
                            cur.releaseMonth != updated.releaseMonth
                    cur.copy(
                        schedulePrecision = updated.schedulePrecision,
                        releaseDate = updated.releaseDate,
                        releaseYear = updated.releaseYear,
                        releaseMonth = updated.releaseMonth,
                        scheduleManual = updated.scheduleManual,
                        scheduleCheckedAt = maxOf(
                            cur.scheduleCheckedAt, updated.scheduleCheckedAt
                        ),
                        reminderEnabled = !cur.reminderOptOut &&
                            (cur.reminderEnabled || updated.reminderEnabled),
                        updatedAt = if (scheduleChanged) {
                            maxOf(cur.updatedAt, updated.updatedAt)
                        } else {
                            cur.updatedAt
                        },
                    )
                }
            }
        }
        outcome.newlyDated.forEach { dated ->
            val current = merged.firstOrNull { it.id == dated.id }
                ?: return@forEach
            if (current.notificationsMuted || current.reminderOptOut) {
                return@forEach
            }
            if (current.reminderEnabled) {
                ReminderScheduler.scheduleReminder(context, current)
                ReminderScheduler.notifyScheduleFound(context, current)
            }
        }
    }
}
