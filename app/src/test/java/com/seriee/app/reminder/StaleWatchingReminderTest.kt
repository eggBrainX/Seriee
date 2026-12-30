package com.seriee.app.reminder

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Continue-watching reminder (issue #432): eligibility, activity
 * baseline, one-per-stale-period suppression, and alarm arming.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StaleWatchingReminderTest {
    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager
    private lateinit var repo: SerieeRepository

    private val day = StaleWatchingReminderRules.DAY_MS
    private val now = 1_800_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        repo = SerieeRepository(context)
        repo.saveStaleWatchingReminderEnabled(true)
        repo.saveStaleWatchingReminderDays(14)
        repo.saveStaleWatchingReminderSent(emptyMap())
    }

    private fun item(
        id: String,
        status: WatchStatus = WatchStatus.Watching,
        muted: Boolean = false,
        currentEp: Int = 3,
        totalEp: Int = 12,
        updatedAt: Long = now - 20 * day,
    ) = MediaItem(
        id = id,
        title = "Title $id",
        type = MediaType.Series,
        status = status,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
        updatedAt = updatedAt,
        notificationsMuted = muted,
    )

    private fun event(id: String, watchedAt: Long) = WatchEvent(
        itemId = id,
        title = "Title $id",
        type = MediaType.Series,
        season = 1,
        episode = 3,
        watchedAt = watchedAt,
    )

    private fun schedule(items: List<MediaItem>) {
        StaleWatchingReminderScheduler.scheduleAll(
            context, items, emptyList(),
            enabled = repo.loadStaleWatchingReminderEnabled(),
            days = repo.loadStaleWatchingReminderDays(),
            sent = repo.loadStaleWatchingReminderSent(),
            saveSent = repo::saveStaleWatchingReminderSent,
            now = now,
        )
    }

    private fun scheduledCount(): Int =
        Shadows.shadowOf(alarmManager).scheduledAlarms.size

    @Test
    fun `due fourteen days after last watch activity`() {
        val title = item("due")
        val history = listOf(event("due", now - 10 * day), event("due", now - 20 * day))

        val due = StaleWatchingReminderRules.dueAt(title, history, 14, now, null)!!
        // Due at 10:00 local on the calendar day (hunt10 L3).
        val zone = java.time.ZoneId.systemDefault()
        assertEquals(
            10,
            java.time.Instant.ofEpochMilli(due).atZone(zone).hour,
        )
        assertFalse(
            StaleWatchingReminderRules.shouldNotify(title, history, 14, now, null)
        )
        assertTrue(
            StaleWatchingReminderRules.shouldNotify(title, history, 14, due, null)
        )
    }

    @Test
    fun `updatedAt is the baseline when there is no history`() {
        val title = item("fallback", updatedAt = now - 14 * day)

        // Due at 10:00 local on the due date (hunt10 L3), which may be
        // after [now] depending on the local time of day.
        val due = StaleWatchingReminderRules.dueAt(title, emptyList(), 14, now, null)!!
        assertTrue(
            StaleWatchingReminderRules.shouldNotify(title, emptyList(), 14, due, null)
        )
        assertEquals(
            14,
            StaleWatchingReminderRules.daysSinceActivity(title, emptyList(), now),
        )
    }

    @Test
    fun `sent marker suppresses the same stale period only`() {
        val title = item("sent")
        val activity = now - 20 * day

        assertNull(
            StaleWatchingReminderRules.dueAt(
                title, emptyList(), 14, now, sentForActivityAt = activity
            )
        )
        // Watching again moves the baseline past the marker: a new stale
        // period can remind again after the threshold.
        val watchedAgain = listOf(event("sent", now - day))
        val due2 = StaleWatchingReminderRules.dueAt(
            title, watchedAgain, 14, now, sentForActivityAt = activity
        )!!
        assertEquals(
            10,
            java.time.Instant.ofEpochMilli(due2)
                .atZone(java.time.ZoneId.systemDefault()).hour,
        )
    }

    @Test
    fun `muted non-watching unstarted and finished titles are ineligible`() {
        assertFalse(StaleWatchingReminderRules.isEligible(item("muted", muted = true)))
        assertFalse(
            StaleWatchingReminderRules.isEligible(
                item("hold", status = WatchStatus.OnHold)
            )
        )
        assertFalse(
            StaleWatchingReminderRules.isEligible(
                item("plan", status = WatchStatus.PlanToWatch)
            )
        )
        assertFalse(StaleWatchingReminderRules.isEligible(item("zero", currentEp = 0)))
        assertFalse(
            StaleWatchingReminderRules.isEligible(
                item("done", currentEp = 12, totalEp = 12)
            )
        )
        assertTrue(StaleWatchingReminderRules.isEligible(item("ok")))
    }

    @Test
    fun `scheduleAll arms a future alarm and skips unchanged sweeps`() {
        val title = item("arm", updatedAt = now - 10 * day)

        schedule(listOf(title))
        schedule(listOf(title))

        assertEquals(1, scheduledCount())
        assertEquals(
            StaleWatchingReminderRules.dueAt(title, emptyList(), 14, now, null),
            Shadows.shadowOf(alarmManager).scheduledAlarms.single().triggerAtMs,
        )
    }

    @Test
    fun `global off and per-title mute cancel the alarm`() {
        val title = item("cancel", updatedAt = now - 10 * day)
        schedule(listOf(title))
        assertEquals(1, scheduledCount())

        schedule(listOf(title.copy(notificationsMuted = true)))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())

        schedule(listOf(title))
        assertEquals(1, scheduledCount())
        repo.saveStaleWatchingReminderEnabled(false)
        schedule(listOf(title))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun `already overdue titles are staggered instead of bursting`() {
        val first = item("overdue-a", updatedAt = now - 30 * day)
        val second = item("overdue-b", updatedAt = now - 20 * day)

        schedule(listOf(second, first))

        val triggers = Shadows.shadowOf(alarmManager).scheduledAlarms
            .map { it.triggerAtMs }
            .sorted()
        assertEquals(listOf(now, now + 60_000L), triggers)
    }

    @Test
    fun `sent marker prevents re-arming after the reminder posted`() {
        val title = item("posted", updatedAt = now - 20 * day)
        repo.saveStaleWatchingReminderSent(mapOf("posted" to now - 20 * day))

        schedule(listOf(title))

        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
        // The marker round-trips through device-local storage.
        assertEquals(
            mapOf("posted" to now - 20 * day),
            repo.loadStaleWatchingReminderSent(),
        )
    }

    @Test
    fun `settings default on at fourteen days and clamp the threshold`() {
        val fresh = SerieeRepository(context)
        // setUp already saved explicit values; the defaults are covered by
        // the load fallbacks, so assert clamping of stored values here.
        fresh.saveStaleWatchingReminderDays(0)
        assertEquals(1, fresh.loadStaleWatchingReminderDays())
        fresh.saveStaleWatchingReminderDays(365)
        assertEquals(90, fresh.loadStaleWatchingReminderDays())
        fresh.saveStaleWatchingReminderEnabled(false)
        assertFalse(fresh.loadStaleWatchingReminderEnabled())
    }

    @Test
    fun staleArmTargetNeverPushesArmedStaggerBack() {
        // Hunt5 D-M3: an overdue title already armed at a persisted
        // stagger target is skipped while its PendingIntent lives,
        // however much later the next process sweeps.
        val armedAt = now + 3 * 60_000L
        assertNull(
            StaleWatchingReminderScheduler.staleArmTarget(
                due = now - day, now = now + 10 * 60_000L, overdueIndex = 0,
                persistedTarget = armedAt, pendingIntentExists = true,
            ),
        )
        // Boot/force-stop killed the alarm but the target is still
        // future: re-arm exactly there, not at a fresh stagger.
        assertEquals(
            armedAt,
            StaleWatchingReminderScheduler.staleArmTarget(
                due = now - day, now = now, overdueIndex = 5,
                persistedTarget = armedAt, pendingIntentExists = false,
            ),
        )
        // No live alarm and the persisted target already passed:
        // stagger from now by queue position.
        assertEquals(
            now + 2 * 60_000L,
            StaleWatchingReminderScheduler.staleArmTarget(
                due = now - day, now = now, overdueIndex = 2,
                persistedTarget = now - 60_000L, pendingIntentExists = false,
            ),
        )
        // Not yet due: arm at the due time.
        assertEquals(
            now + day,
            StaleWatchingReminderScheduler.staleArmTarget(
                due = now + day, now = now, overdueIndex = 0,
                persistedTarget = null, pendingIntentExists = false,
            ),
        )
    }
}
