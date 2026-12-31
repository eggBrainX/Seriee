package com.seriee.app.reminder

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.seriee.app.MainActivity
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

/** Namespaces separating the reminder families' ids and tap intents. */
internal const val REMINDER_NS_AIRING = "airing"
internal const val REMINDER_NS_STALE = "stale"

/**
 * Stable, namespaced id for a reminder notification. The bare
 * `itemId.hashCode()` used before let the airing and stale families
 * (and any hash-colliding titles) replace each other's notifications;
 * the namespace keeps the families apart. Never 0, which
 * NotificationManager reserves.
 */
internal fun reminderNotificationId(namespace: String, itemId: String): Int =
    namespacedHash("seriee-notif:$namespace:$itemId")

/**
 * Notification tag carrying the full identity (hunt10 M4): the 32-bit id
 * alone can collide between titles (or with the fixed update id), and
 * notify(id) without a tag lets a colliding title replace another's
 * notification. Tag+id is the identity Android actually keys on.
 */
internal fun reminderNotificationTag(namespace: String, itemId: String): String =
    "seriee-notif:$namespace:$itemId"

internal const val REMINDER_GROUP = "seriee-reminders"

/** Request code for a reminder alarm PendingIntent, namespaced like [reminderNotificationId]. */
internal fun reminderAlarmRequestCode(namespace: String, itemId: String): Int =
    namespacedHash("seriee-alarm:$namespace:$itemId")

private fun namespacedHash(key: String): Int =
    key.hashCode().let { if (it == 0) 1 else it }

/**
 * Tap PendingIntent for a reminder notification. Carries the per-install
 * launch token MainActivity requires before honouring `open_media_id`
 * (same trust rule as the `seriee://item` widget links), a data URI that
 * distinguishes this intent from every other title/family (extras do not
 * count towards PendingIntent identity), and CLEAR_TOP/SINGLE_TOP instead
 * of CLEAR_TASK so tapping a notification reuses the running task and
 * its back stack instead of destroying it.
 */
internal fun reminderTapPendingIntent(
    context: Context,
    namespace: String,
    itemId: String,
): PendingIntent {
    val tapIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        data = Uri.parse("seriee://reminder-open/$namespace/${Uri.encode(itemId)}")
        putExtra(MainActivity.EXTRA_OPEN_MEDIA_ID, itemId)
        putExtra(
            MainActivity.EXTRA_LAUNCH_TOKEN,
            SerieeRepository.shared(context).widgetLaunchToken(),
        )
    }
    return PendingIntent.getActivity(
        context,
        namespacedHash("seriee-tap:$namespace:$itemId"),
        tapIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/**
 * Whether reminder content must be redacted right now. Fails closed: if the
 * lock setting cannot be read, redact rather than risk leaking a title.
 */
internal fun reminderRedactionRequired(context: Context): Boolean =
    runCatching { SerieeRepository.shared(context).loadAppLock() }.getOrDefault(true)
