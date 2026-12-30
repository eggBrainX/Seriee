package com.seriee.app.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.seriee.app.MainActivity
import com.seriee.app.R
import com.seriee.app.data.AiChatTurn
import com.seriee.app.data.AiClient
import com.seriee.app.data.AiScheduledTask
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.buildAiSystemPrompt
import com.seriee.app.data.parseAiPlan
import com.seriee.app.debug.AppLogger

/**
 * Background runner for AI scheduled checks (hunt9 M4). Each enabled
 * task gets an inexact alarm (no exact-alarm permission needed for a
 * multi-day check); when it fires, the check runs against the
 * configured provider, the report is stored on the task, any plan it
 * proposes is parked for review in the assistant (never applied),
 * and a notification tells the user. [AiScheduledTask.lastRunMillis]
 * advances only on success — a failure retries in an hour instead
 * of consuming the schedule. Nothing runs while the assistant is
 * disabled, unacknowledged for the provider, or keyless.
 */
object AiScheduledAlarm {

    private const val CHANNEL_ID = "seriee_ai_scheduled"
    const val ACTION_RUN = "com.seriee.app.action.AI_SCHEDULED_RUN"
    private const val EXTRA_TASK_ID = "ai_task_id"

    fun scheduleAll(context: Context, tasks: List<AiScheduledTask>) {
        val now = System.currentTimeMillis()
        tasks.forEach { task ->
            if (task.enabled) schedule(context, task, task.nextRunMillis(now))
            else cancel(context, task.id)
        }
    }

    fun schedule(context: Context, task: AiScheduledTask, atMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE)
            as? AlarmManager ?: return
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, atMillis, pendingIntent(context, task.id)
            )
        }
    }

    fun cancel(context: Context, taskId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE)
            as? AlarmManager ?: return
        runCatching { alarmManager.cancel(pendingIntent(context, taskId)) }
    }

    private fun pendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, AiScheduledReceiver::class.java).apply {
            action = ACTION_RUN
            data = Uri.parse("seriee://ai-scheduled/${Uri.encode(taskId)}")
            putExtra(EXTRA_TASK_ID, taskId)
        }
        return PendingIntent.getBroadcast(
            context,
            ("ai-scheduled:$taskId").hashCode().let { if (it == 0) 1 else it },
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    internal fun taskIdOf(intent: Intent): String? =
        intent.getStringExtra(EXTRA_TASK_ID)

    internal fun notifyResult(context: Context, task: AiScheduledTask) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.ai_scheduled_channel),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val locked = reminderRedactionRequired(context)
        val title = context.getString(R.string.ai_scheduled_notification_title)
        val body = if (locked) {
            context.getString(R.string.reminder_locked_body)
        } else {
            task.lastResult.take(180).ifBlank { task.text }
        }
        val tap = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(
                if (locked) {
                    NotificationCompat.VISIBILITY_SECRET
                } else {
                    NotificationCompat.VISIBILITY_PRIVATE
                }
            )
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    ("ai-scheduled-tap:${task.id}").hashCode(),
                    tap,
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
                )
            )
            .setAutoCancel(true)
            .build()
        runCatching {
            manager.notify(
                ("ai-scheduled-notif:${task.id}").hashCode()
                    .let { if (it == 0) 1 else it },
                notification
            )
        }
    }
}

class AiScheduledReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AiScheduledAlarm.ACTION_RUN) return
        val taskId = AiScheduledAlarm.taskIdOf(intent) ?: return
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                runCheck(appContext, taskId)
            } catch (err: Throwable) {
                AppLogger.w("AiScheduled", "Scheduled check failed", err)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun runCheck(context: Context, taskId: String) {
        val repo = SerieeRepository.shared(context)
        val tasks = repo.loadAiScheduledTasks()
        val task = tasks.firstOrNull { it.id == taskId } ?: return
        if (!task.enabled) return
        val config = repo.loadAiConfig()
        val key = repo.loadAiApiKey(config.provider)
        if (!config.enabled || !config.privacyAck || key.isBlank()) {
            // Not a run: retry later without consuming the schedule.
            AiScheduledAlarm.schedule(
                context, task,
                System.currentTimeMillis() + AiScheduledTask.RETRY_DELAY_MS
            )
            return
        }
        val reply = runCatching {
            AiClient.chat(
                config = config,
                apiKey = key,
                systemPrompt = buildAiSystemPrompt(
                    config,
                    repo.loadItems(),
                    memories = repo.loadAiMemories()
                ),
                userMessage = task.text,
                history = emptyList<AiChatTurn>()
            )
        }.getOrNull()
        if (reply == null) {
            AiScheduledAlarm.schedule(
                context, task,
                System.currentTimeMillis() + AiScheduledTask.RETRY_DELAY_MS
            )
            return
        }
        val plan = parseAiPlan(reply)
        if (plan.actions.any { it.isMutating }) {
            // Parked for explicit review in the assistant; a
            // background check never applies anything by itself.
            repo.saveAiScheduledReply(reply)
        }
        val now = System.currentTimeMillis()
        val updated = task.copy(
            lastRunMillis = now,
            lastResult = plan.message.take(4_000)
        )
        val all = repo.loadAiScheduledTasks().map {
            if (it.id == task.id) updated else it
        }
        repo.saveAiScheduledTasks(all)
        AiScheduledAlarm.schedule(context, updated, updated.nextRunMillis(now))
        AiScheduledAlarm.notifyResult(context, updated)
    }
}
