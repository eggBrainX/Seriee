package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import com.seriee.app.ui.SeriePalette
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Widget 8 — the current month as one drawn bitmap: weekday header, today
 * highlighted, and a dot under days with a known next airing.
 */
class MiniCalendarWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_calendar, appWidgetManager, appWidgetId, palette,
            minH = 150f, maxH = 240f,
        )
        val now = System.currentTimeMillis()
        views.setTextColor(R.id.calendar_month, palette.text.toArgb())
        views.setTextColor(R.id.calendar_legend, palette.muted.toArgb())
        views.setTextViewText(
            R.id.calendar_month,
            SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(now)),
        )
        val month = WidgetData.calendarMonth(snapshot.items, now)
        views.setImageViewBitmap(
            R.id.calendar_grid,
            drawMonth(context, month, palette),
        )
        views.setOnClickPendingIntent(R.id.calendar_grid, openAppPendingIntent(context, dest = "calendar"))
        views.setContentDescription(
            R.id.calendar_grid,
            context.getString(R.string.widget_calendar_description) + ": " +
                month.airingDays.sorted().joinToString(", "),
        )
        return views
    }

    private fun drawMonth(context: Context, month: WidgetData.CalendarMonth, palette: SeriePalette): Bitmap {
        val width = dpPx(context, 300f)
        val height = dpPx(context, 168f)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cols = 7
        val rows = 6 // header + up to 5 week rows fit most months; 6-row months share the last row space
        val cellW = width / cols.toFloat()
        val cellH = height / (rows + 1).toFloat()

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted.toArgb()
            textAlign = Paint.Align.CENTER
            textSize = cellH * 0.42f
            isFakeBoldText = true
        }
        val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.text.toArgb()
            textAlign = Paint.Align.CENTER
            textSize = cellH * 0.46f
        }
        val todayTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.onPrimary.toArgb()
            textAlign = Paint.Align.CENTER
            textSize = cellH * 0.46f
            isFakeBoldText = true
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primary.toArgb() }
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primary.toArgb() }

        val symbols = DateFormatSymbols(Locale.getDefault())
        val firstCalDay = Calendar.getInstance(Locale.getDefault()).firstDayOfWeek
        val dayOrder = IntArray(7) { ((firstCalDay - 1 + it) % 7) + 1 }
        for (col in 0 until cols) {
            val label = symbols.shortWeekdays.getOrNull(dayOrder[col])?.take(1) ?: ""
            val cx = cellW * col + cellW / 2f
            canvas.drawText(label, cx, cellH * 0.72f, headerPaint)
        }

        val weekRows = (month.startOffset + month.daysInMonth + cols - 1) / cols
        val rowH = (height - cellH) / weekRows.toFloat()
        var day = 1
        for (row in 0 until weekRows) {
            for (col in 0 until cols) {
                if (row == 0 && col < month.startOffset) continue
                if (day > month.daysInMonth) break
                val cx = cellW * col + cellW / 2f
                val cy = cellH + rowH * row + rowH / 2f
                val isToday = day == month.todayDay
                if (isToday) {
                    canvas.drawCircle(cx, cy, minOf(cellW, rowH) * 0.34f, circlePaint)
                }
                val paint = if (isToday) todayTextPaint else dayPaint
                val baseline = cy - (paint.descent() + paint.ascent()) / 2f
                canvas.drawText(day.toString(), cx, baseline, paint)
                if (day in month.airingDays) {
                    canvas.drawCircle(cx, cy + rowH * 0.34f, cellH * 0.07f, dotPaint)
                }
                day++
            }
        }
        return bitmap
    }
}
