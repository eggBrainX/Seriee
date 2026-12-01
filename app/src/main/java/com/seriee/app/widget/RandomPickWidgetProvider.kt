package com.seriee.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import kotlin.random.Random

/**
 * Widget 4 — a random Plan to Watch title. The dice button broadcasts
 * [ACTION_REROLL] to this provider, which re-renders with a fresh pick
 * without opening the app.
 */
class RandomPickWidgetProvider : SerieeWidgetBase() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REROLL) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                android.content.ComponentName(context, RandomPickWidgetProvider::class.java)
            )
            enqueueUpdate(context, manager, ids)
            return
        }
        super.onReceive(context, intent)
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
        // Re-roll until the pick differs from the last one shown, when possible.
        var pick = WidgetData.randomPick(snapshot.items, Random(System.nanoTime()))
        var guard = 0
        while (plan.size > 1 && pick?.id == lastPickId && guard < 6) {
            pick = WidgetData.randomPick(snapshot.items, Random(System.nanoTime() + guard))
            guard++
        }
        if (pick != null) lastPickId = pick.id

        setEmpty(views, pick == null, R.id.widget_empty, R.id.random_content)
        if (pick == null) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        views.setTextColor(R.id.random_title, palette.text.toArgb())
        views.setTextColor(R.id.random_name, palette.text.toArgb())
        views.setTextColor(R.id.random_from, palette.muted.toArgb())
        views.setTextColor(R.id.random_roll_text, palette.onAccent.toArgb())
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
        views.setOnClickPendingIntent(R.id.random_roll, rerollPendingIntent(context))
        views.setContentDescription(R.id.random_roll, context.getString(R.string.widget_random_roll))
        return views
    }

    private fun rerollPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, RandomPickWidgetProvider::class.java).setAction(ACTION_REROLL)
        return PendingIntent.getBroadcast(
            context,
            REROLL_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_REROLL = "com.seriee.app.widget.ACTION_REROLL"
        private const val REROLL_REQUEST_CODE = 0x5EED
        @Volatile
        private var lastPickId: String? = null
    }
}
