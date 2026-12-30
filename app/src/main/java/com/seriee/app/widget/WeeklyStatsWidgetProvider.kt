package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import com.seriee.app.ui.SeriePalette
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

/** Widget 3 — this week's episodes, watch time, streak, and a daily bar chart. */
class WeeklyStatsWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_stats, appWidgetManager, appWidgetId, palette,
            minH = 100f, maxH = 200f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val stats = WidgetData.weeklyStats(
            snapshot.items, snapshot.history, System.currentTimeMillis(), snapshot.streakDays,
        )
        val empty = stats.totalEpisodes == 0 && stats.streakDays == 0
        setEmpty(views, empty, R.id.widget_empty, R.id.stats_content)
        if (empty) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        views.setTextColor(R.id.stats_title, palette.text.toArgb())
        views.setTextColor(R.id.stats_streak, palette.primaryForeground.toArgb())
        views.setTextColor(R.id.stats_episodes, palette.text.toArgb())
        views.setTextColor(R.id.stats_duration, palette.muted.toArgb())
        if (stats.streakDays > 0) {
            views.setTextViewText(
                R.id.stats_streak,
                context.getString(R.string.widget_stats_streak, stats.streakDays),
            )
        } else {
            views.setTextViewText(R.id.stats_streak, "")
        }
        views.setTextViewText(
            R.id.stats_episodes,
            context.resources.getQuantityString(
                R.plurals.widget_episode_count,
                stats.totalEpisodes,
                stats.totalEpisodes,
            ),
        )
        views.setTextViewText(R.id.stats_duration, formatDuration(context, stats.estimatedMinutes))
        views.setImageViewBitmap(
            R.id.stats_chart,
            drawChart(context, stats.dailyCounts, palette),
        )
        views.setContentDescription(
            R.id.stats_chart,
            context.getString(R.string.widget_stats_title) + ": " +
                stats.dailyCounts.joinToString(", "),
        )
        views.setOnClickPendingIntent(R.id.stats_content, openAppPendingIntent(context, dest = "stats"))
        return views
    }

    private fun formatDuration(context: Context, minutes: Int): String {
        val hours = minutes / 60
        val rest = minutes % 60
        return if (hours > 0) {
            context.getString(R.string.widget_duration_hm, hours, rest)
        } else {
            context.getString(R.string.widget_duration_m, rest)
        }
    }

    /** One bitmap with 7 bars (Mon..Sun) and their weekday initials. */
    private fun drawChart(context: Context, counts: List<Int>, palette: SeriePalette): Bitmap {
        val width = dpPx(context, 300f)
        val height = dpPx(context, 72f)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
        val labelHeight = height * 0.22f
        val chartHeight = height - labelHeight - 4f
        val slot = width / 7f
        val barWidth = slot * 0.52f

        // Baseline.
        paint.color = palette.border.toArgb()
        canvas.drawRect(0f, chartHeight, width.toFloat(), chartHeight + 2f, paint)

        val symbols = DateFormatSymbols(Locale.getDefault())
        val firstCalDay = Calendar.getInstance(Locale.getDefault()).firstDayOfWeek
        val dayOrder = IntArray(7) { ((firstCalDay - 1 + it) % 7) + 1 }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted.toArgb()
            textAlign = Paint.Align.CENTER
            textSize = labelHeight * 0.72f
        }
        counts.forEachIndexed { index, count ->
            val cx = slot * index + slot / 2f
            val barHeight = if (count == 0) 3f else (count.toFloat() / max) * (chartHeight - 6f)
            paint.color = if (count == max && count > 0) palette.primary.toArgb() else palette.muted.toArgb()
            val rect = RectF(cx - barWidth / 2f, chartHeight - barHeight, cx + barWidth / 2f, chartHeight)
            val radius = minOf(6f, barWidth / 2f)
            canvas.drawRoundRect(rect, radius, radius, paint)
            val label = symbols.shortWeekdays.getOrNull(dayOrder[index])?.take(1) ?: ""
            canvas.drawText(label, cx, height - labelHeight * 0.18f, labelPaint)
        }
        return bitmap
    }
}
