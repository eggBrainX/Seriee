package com.seriee.app.reminder

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Alarm arming/cancelling through [ReminderScheduler.scheduleReminder]:
 * a disabled, muted, completed or dropped title must not keep a stale
 * alarm (issue #153), and a past premiere must not block a future air
 * date (issue #151).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderSchedulerAlarmTest {
    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager
    private val future = System.currentTimeMillis() + 3_600_000L
    private val past = System.currentTimeMillis() - 86_400_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    }

    private fun item(
        status: WatchStatus = WatchStatus.Watching,
        reminderEnabled: Boolean = true,
        notificationsMuted: Boolean = false,
        releaseDate: Long? = past,
        nextAirAt: Long? = future,
    ) = MediaItem(
        id = "x", title = "T", type = MediaType.Series, status = status, poster = "",
        releaseDate = releaseDate, nextAirAt = nextAirAt, nextEpisode = 3,
        reminderEnabled = reminderEnabled, notificationsMuted = notificationsMuted,
    )

    private fun scheduledCount(): Int = Shadows.shadowOf(alarmManager).scheduledAlarms.size

    @Test
    fun `past premiere with future air date arms an alarm`() {
        ReminderScheduler.scheduleReminder(context, item())
        assertEquals(1, scheduledCount())
        assertEquals(
            future,
            Shadows.shadowOf(alarmManager).scheduledAlarms.single().triggerAtMs,
        )
    }

    @Test
    fun `disabling reminders cancels the armed alarm`() {
        ReminderScheduler.scheduleReminder(context, item())
        assertEquals(1, scheduledCount())
        ReminderScheduler.scheduleReminder(context, item(reminderEnabled = false))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun `muting cancels the armed alarm`() {
        ReminderScheduler.scheduleReminder(context, item())
        ReminderScheduler.scheduleReminder(context, item(notificationsMuted = true))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun `completed and dropped titles keep no alarm`() {
        ReminderScheduler.scheduleReminder(context, item())
        ReminderScheduler.scheduleReminder(context, item(status = WatchStatus.Completed))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())

        ReminderScheduler.scheduleReminder(context, item())
        assertEquals(1, scheduledCount())
        ReminderScheduler.scheduleReminder(context, item(status = WatchStatus.Dropped))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun `re-scheduling an unchanged reminder keeps exactly one alarm`() {
        ReminderScheduler.scheduleReminder(context, item())
        ReminderScheduler.scheduleReminder(context, item())
        ReminderScheduler.scheduleReminder(context, item())
        assertEquals(1, scheduledCount())
        assertEquals(
            future,
            Shadows.shadowOf(alarmManager).scheduledAlarms.single().triggerAtMs,
        )
    }

    @Test
    fun `changed air date replaces the armed alarm`() {
        ReminderScheduler.scheduleReminder(context, item())
        val later = future + 3_600_000L
        ReminderScheduler.scheduleReminder(context, item(nextAirAt = later))
        assertEquals(1, scheduledCount())
        assertEquals(
            later,
            Shadows.shadowOf(alarmManager).scheduledAlarms.single().triggerAtMs,
        )
    }

    @Test
    fun `cancel then re-schedule same item re-arms`() {
        ReminderScheduler.scheduleReminder(context, item())
        ReminderScheduler.cancelReminder(context, "x")
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
        ReminderScheduler.scheduleReminder(context, item())
        assertEquals(1, scheduledCount())
    }

    @Test
    fun `no future target arms nothing`() {
        ReminderScheduler.scheduleReminder(context, item(nextAirAt = past))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }
}
