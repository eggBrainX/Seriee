package com.seriee.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import com.seriee.app.data.safeGetString
import kotlin.random.Random

/**
 * Widget 4 — a random Plan to Watch title. The dice button broadcasts
 * [ACTION_REROLL] to the non-exported [RandomPickRerollReceiver], which
 * re-rolls **only this instance** with a fresh pick without opening the
 * app. The re-roll deliberately does not live in this provider's
 * [onReceive]: the provider is exported for APPWIDGET_UPDATE, so any app
 * could spoof the custom action (re-roll/toast spam).
 *
 * Each placed instance keeps its own persisted pick (keyed by appWidgetId),
 * so re-rendering without a data change is stable and instances never share
 * process-global state. A re-roll picks a *different* title when one is
 * available and updates only the instance that was tapped.
 */
class RandomPickWidgetProvider : SerieeWidgetBase() {

    /**
     * Drop removed instances' persisted picks. Hunt5 D-M2: onDeleted
     * runs after the system has already unplaced the ids, so the old
     * "only clear ids still placed" anti-spoof check inverted the
     * cleanup — legitimate deletions never cleared anything and a
     * reused appWidgetId inherited the stale pick. Accept the ids as
     * given: the worst a spoofed APPWIDGET_DELETED can do is clear a
     * pick, which the next render simply re-rolls.
     */
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { writePick(context.applicationContext, it, null) }
    }

    /**
     * Re-rolls one instance and re-renders only it. Called by
     * [RandomPickRerollReceiver] on [widgetExecutor].
     */
    internal fun reroll(context: Context, appWidgetId: Int) {
        val appContext = context.applicationContext
        runCatching {
            val manager = AppWidgetManager.getInstance(appContext)
            val snapshot = loadWidgetSnapshot(appContext)
            if (snapshot.locked) {
                // The empty locked snapshot must not erase the pick or
                // claim the plan list is empty (issue #290).
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(appContext, R.string.widget_random_locked, Toast.LENGTH_SHORT).show()
                }
                manager.updateAppWidget(appWidgetId, render(appContext, manager, appWidgetId, snapshot))
                return@runCatching
            }
            val plan = WidgetData.planToWatch(snapshot.items)
            val current = readPick(appContext, appWidgetId)
            // One freshly seeded Random per re-roll; never re-seeded.
            val next = WidgetData.randomPick(plan, Random(System.nanoTime()), excludeId = current)
                ?: plan.firstOrNull { it.id == current }
            writePick(appContext, appWidgetId, next?.id)
            manager.updateAppWidget(appWidgetId, render(appContext, manager, appWidgetId, snapshot))
            // With fewer than two candidates the re-roll can only keep
            // the current title, so tell the user why nothing changed.
            if (plan.size < 2) {
                val message = if (plan.isEmpty()) {
                    R.string.widget_random_empty
                } else {
                    R.string.widget_random_only_one
                }
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
                }
            }
        }.onFailure { err ->
            com.seriee.app.debug.AppLogger.w("Widget", "Random pick re-roll failed", err)
        }
    }

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_random, appWidgetManager, appWidgetId, palette,
            minW = 100f, maxW = 200f, minH = 100f, maxH = 200f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val plan = WidgetData.planToWatch(snapshot.items)
        // While locked the snapshot is empty by design: render the
        // neutral empty state without touching the persisted pick, so
        // the same title is still there after unlock (issue #290).
        val pick = if (snapshot.locked) null else currentOrChosenPick(context, appWidgetId, plan)

        setEmpty(views, pick == null, R.id.widget_empty, R.id.random_content)
        if (pick == null) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        views.setTextColor(R.id.random_title, palette.text.toArgb())
        views.setTextColor(R.id.random_name, palette.text.toArgb())
        views.setTextColor(R.id.random_from, palette.muted.toArgb())
        views.setTextColor(R.id.random_roll_text, palette.onPrimary.toArgb())
        views.setTextViewText(R.id.random_name, pick.title)
        views.setImageViewBitmap(
            R.id.random_poster,
            posterBitmap(context, pick, palette, dpPx(context, 48f), dpPx(context, 72f)),
        )
        views.setImageViewBitmap(
            R.id.random_roll_bg,
            accentBitmap(palette, dpPx(context, 160f), dpPx(context, 36f), renderDensity(context)),
        )
        views.setOnClickPendingIntent(R.id.random_content, detailPendingIntent(context, pick.id))
        // Attach the re-roll to the button and both of its children: some
        // launchers deliver the tap to the topmost child, so one target alone
        // can swallow the press and the dice appears dead.
        val reroll = rerollPendingIntent(context, appWidgetId)
        views.setOnClickPendingIntent(R.id.random_roll, reroll)
        views.setOnClickPendingIntent(R.id.random_roll_bg, reroll)
        views.setOnClickPendingIntent(R.id.random_roll_text, reroll)
        views.setContentDescription(R.id.random_roll, context.getString(R.string.widget_random_roll))
        return views
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // #336: ignore a spoofed APPWIDGET_DISABLED while instances
        // are still placed; only the real last removal clears picks.
        val placed = android.appwidget.AppWidgetManager.getInstance(context)
            .getAppWidgetIds(android.content.ComponentName(context, javaClass))
        if (placed.isEmpty()) {
            prefs(context.applicationContext).edit().clear().apply()
        }
    }

    /** Per-instance pick; keep a still-valid stored one, otherwise choose once. */
    private fun currentOrChosenPick(context: Context, appWidgetId: Int, plan: List<com.seriee.app.data.MediaItem>): com.seriee.app.data.MediaItem? {
        val storedId = readPick(context, appWidgetId)
        plan.firstOrNull { it.id == storedId }?.let { return it }
        // One freshly seeded Random per selection; never re-seeded in a loop.
        val chosen = WidgetData.randomPick(plan, Random(System.nanoTime()))
        writePick(context, appWidgetId, chosen?.id)
        return chosen
    }

    private fun rerollPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, RandomPickRerollReceiver::class.java)
            .setAction(ACTION_REROLL)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        return PendingIntent.getBroadcast(
            context,
            // Unique per instance so one widget's dice never targets another.
            appWidgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun pickKey(appWidgetId: Int) = "pick_$appWidgetId"

    private fun readPick(context: Context, appWidgetId: Int): String? =
        prefs(context).safeGetString(pickKey(appWidgetId), null)

    private fun writePick(context: Context, appWidgetId: Int, id: String?) {
        prefs(context).edit().apply {
            if (id == null) remove(pickKey(appWidgetId)) else putString(pickKey(appWidgetId), id)
        }.apply()
    }

    companion object {
        const val ACTION_REROLL = "com.seriee.app.widget.ACTION_REROLL"
        private const val PREFS = "random_pick_widgets"
    }
}

/**
 * Non-exported target for the Random Pick dice button, mirroring
 * [WidgetIncrementReceiver]: the provider itself is exported for
 * APPWIDGET_UPDATE, so handling the custom re-roll action there would
 * let any app spoof it with an explicit intent.
 */
class RandomPickRerollReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RandomPickWidgetProvider.ACTION_REROLL) return
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        // Only the tapped instance re-rolls; ignore a malformed broadcast.
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val pending = goAsync()
        widgetExecutor.execute {
            try {
                RandomPickWidgetProvider().reroll(context, appWidgetId)
            } finally {
                pending.finish()
            }
        }
    }
}
