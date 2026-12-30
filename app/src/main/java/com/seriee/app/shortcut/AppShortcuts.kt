package com.seriee.app.shortcut

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.seriee.app.MainActivity
import com.seriee.app.R
import com.seriee.app.data.SerieeRepository

/**
 * Launcher long-press shortcuts (issue #420): Add title, Search, Tonight
 * and Random pick.
 *
 * These are *dynamic* shortcuts, published at runtime, on purpose: the
 * intent each one carries includes the per-install launch token, so
 * MainActivity can tell a genuine shortcut tap from another app spoofing
 * a `widget_dest` navigation (#336). A static shortcuts.xml cannot carry
 * the token. Shortcut intents are held by the launcher/system and are not
 * readable by other apps.
 *
 * Destinations land through the same path as the Quick Actions widget, so
 * app-lock deferral (#172) applies unchanged: while locked the
 * destination stays pending and lands after unlock.
 */
object AppShortcuts {

    private data class Spec(
        val id: String,
        val dest: String,
        val shortLabelRes: Int,
        val longLabelRes: Int,
        val iconRes: Int,
    )

    private val specs = listOf(
        Spec("add", "add", R.string.shortcut_add, R.string.shortcut_add_long, R.drawable.ic_shortcut_add),
        Spec("search", "search", R.string.shortcut_search, R.string.shortcut_search_long, R.drawable.ic_shortcut_search),
        Spec("tonight", "tonight", R.string.shortcut_tonight, R.string.shortcut_tonight_long, R.drawable.ic_shortcut_tonight),
        Spec("random", "random", R.string.shortcut_random, R.string.shortcut_random_long, R.drawable.ic_shortcut_random),
    )

    /** Destination strings the shortcuts publish; MainActivity allowlists the same set. */
    val destinations: Set<String> = specs.map { it.dest }.toSet()

    @Volatile private var lastPublishedKey: String? = null

    fun reportUsed(context: Context, dest: String) {
        specs.firstOrNull { it.dest == dest }?.let {
            runCatching { ShortcutManagerCompat.reportShortcutUsed(context, it.id) }
        }
    }

    fun publish(context: Context) {
        val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
        if (max <= 0) return
        val token = SerieeRepository(context).widgetLaunchToken()
        val locale = java.util.Locale.getDefault().toLanguageTag()
        val key = "$token|$max|$locale"
        if (key == lastPublishedKey) return
        val shortcuts = specs.take(max).map { spec ->
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("seriee://dest/${spec.dest}")
                putExtra(MainActivity.EXTRA_WIDGET_DEST, spec.dest)
                putExtra(MainActivity.EXTRA_LAUNCH_TOKEN, token)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            ShortcutInfoCompat.Builder(context, spec.id)
                .setShortLabel(context.getString(spec.shortLabelRes))
                .setLongLabel(context.getString(spec.longLabelRes))
                .setIcon(IconCompat.createWithResource(context, spec.iconRes))
                .setIntent(intent)
                .build()
        }
        if (runCatching {
                ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
            }.getOrDefault(false)
        ) {
            lastPublishedKey = key
            // Refresh pinned copies' labels/intents too.
            runCatching { ShortcutManagerCompat.updateShortcuts(context, shortcuts) }
        }
    }
}
