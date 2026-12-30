package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import com.seriee.app.ui.SeriePalette

/** Widget 10 — ring progress toward the weekly episode goal. */
class WeeklyGoalWidgetProvider : SerieeWidgetBase() {

    /**
     * Refresh only placed Weekly Goal widgets (not every widget). The weekly
     * goal value only affects this provider, so a stepper change needn't fan
     * out to the whole app.
     */
    fun notifyChanged(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = manager.getAppWidgetIds(ComponentName(appContext, WeeklyGoalWidgetProvider::class.java))
        enqueueUpdate(appContext, manager, ids)
    }

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_goal, appWidgetManager, appWidgetId, palette,
            minW = 100f, maxW = 220f, minH = 100f, maxH = 180f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val empty = snapshot.items.isEmpty() && snapshot.history.isEmpty()
        setEmpty(views, empty, R.id.widget_empty, R.id.goal_content)
        if (empty) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        val progress = WidgetData.goalProgress(snapshot.history, snapshot.weeklyGoal, System.currentTimeMillis())
        views.setTextColor(R.id.goal_percent, palette.text.toArgb())
        views.setTextColor(R.id.goal_progress, palette.text.toArgb())
        views.setTextColor(R.id.goal_caption, palette.muted.toArgb())
        views.setTextColor(R.id.goal_status, palette.primaryForeground.toArgb())
        views.setImageViewBitmap(
            R.id.goal_ring,
            drawRing(progress.percent, palette, dpPx(context, 60f)),
        )
        views.setTextViewText(R.id.goal_percent, "${progress.percent}%")
        views.setTextViewText(
            R.id.goal_progress,
            context.getString(R.string.widget_goal_progress, progress.done, progress.goal),
        )
        views.setTextViewText(
            R.id.goal_status,
            if (progress.remaining > 0) {
                context.getString(R.string.widget_goal_left, progress.remaining)
            } else {
                context.getString(R.string.widget_goal_done)
            },
        )
        views.setContentDescription(
            R.id.goal_ring,
            context.getString(R.string.widget_goal_progress, progress.done, progress.goal),
        )
        views.setOnClickPendingIntent(R.id.goal_content, openAppPendingIntent(context, dest = "stats"))
        return views
    }

    /** Track + progress arc as one bitmap; the % label is a TextView on top. */
    private fun drawRing(percent: Int, palette: SeriePalette, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = sizePx * 0.13f
        val inset = stroke / 2f + 1f
        val rect = RectF(inset, inset, sizePx - inset, sizePx - inset)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.border.toArgb()
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        canvas.drawArc(rect, 0f, 360f, false, track)
        if (percent > 0) {
            val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.primary.toArgb()
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawArc(rect, -90f, percent.coerceIn(0, 100) * 3.6f, false, arc)
        }
        return bitmap
    }
}
