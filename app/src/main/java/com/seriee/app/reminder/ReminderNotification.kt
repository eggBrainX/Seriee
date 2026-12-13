package com.seriee.app.reminder

import android.content.Context
import androidx.core.app.NotificationCompat
import com.seriee.app.R
import com.seriee.app.data.SerieeRepository

/** Title/body/visibility a reminder notification is posted with. */
internal data class ReminderNotificationContent(
    val title: String,
    val text: String,
    val visibility: Int,
)

/**
 * Issue #178: reminder notifications sit outside the app lock, like the
 * widgets redacted for #102. When the lock is enabled the posted content is
 * generic (no series title, episode, or type) and marked
 * [NotificationCompat.VISIBILITY_SECRET], so nothing identifying shows on
 * the lockscreen even with "show all" notifications. When the lock is off
 * the caller's title/text pass through unchanged.
 */
internal fun reminderNotificationContent(
    context: Context,
    appLockEnabled: Boolean,
    title: String,
    text: String,
    lockedTitle: String = context.getString(R.string.reminder_locked_title),
    lockedText: String = context.getString(R.string.reminder_locked_body),
): ReminderNotificationContent =
    if (appLockEnabled) {
        ReminderNotificationContent(
            title = lockedTitle,
            text = lockedText,
            visibility = NotificationCompat.VISIBILITY_SECRET,
        )
    } else {
        ReminderNotificationContent(
            title = title,
            text = text,
            visibility = NotificationCompat.VISIBILITY_PRIVATE,
        )
    }

/**
 * Whether reminder content must be redacted right now. Fails closed: if the
 * lock setting cannot be read, redact rather than risk leaking a title.
 */
internal fun reminderRedactionRequired(context: Context): Boolean =
    runCatching { SerieeRepository.shared(context).loadAppLock() }.getOrDefault(true)
