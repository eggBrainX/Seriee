package com.seriee.app.reminder

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Issue #178: reminder content is redacted while the app lock is enabled. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderNotificationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `locked content is generic and secret`() {
        val content = reminderNotificationContent(
            context,
            appLockEnabled = true,
            title = "🔔 Ep 7 airs today!",
            text = "Series \"Secret Title\" has a new episode.",
        )
        assertFalse(content.title.contains("Secret Title"))
        assertFalse(content.title.contains("Ep 7"))
        assertFalse(content.text.contains("Secret Title"))
        assertEquals(NotificationCompat.VISIBILITY_SECRET, content.visibility)
    }

    @Test
    fun `unlocked content passes through unchanged`() {
        val content = reminderNotificationContent(
            context,
            appLockEnabled = false,
            title = "🔔 Ep 7 airs today!",
            text = "Series \"Secret Title\" has a new episode.",
        )
        assertEquals("🔔 Ep 7 airs today!", content.title)
        assertEquals("Series \"Secret Title\" has a new episode.", content.text)
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, content.visibility)
    }

    @Test
    fun `redaction follows the persisted app lock setting`() {
        // App lock is device-local now (hunt9 M4): a legacy settings
        // value is adopted once and never re-read, so toggle through
        // the repository like the settings UI does.
        val repo = com.seriee.app.data.SerieeRepository.shared(context)
        repo.saveAppLock(true)
        assertEquals(true, reminderRedactionRequired(context))
        repo.saveAppLock(false)
        assertEquals(false, reminderRedactionRequired(context))
    }
}
