package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import android.text.format.DateFormat
import java.util.Date

/** Widget 2 — countdown to the soonest upcoming release. */
class CountdownWidgetProvider : SerieeWidgetBase() {

    override fun onDisabled(context: Context) {
        // Ignore a spoofed APPWIDGET_DISABLED while countdown widgets
        // are still placed (same guard as Random Pick's onDisabled).
        val placed = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(android.content.ComponentName(context, javaClass))
        if (placed.isNotEmpty()) return
        // No countdown widget left: drop the noted target so the
        // shared alarm returns to plain midnight.
        SerieeWidgetProvider.clearCountdownTarget()
        super.onDisabled(context)
        // Hunt5 D-L8: re-arm now instead of leaving the alarm at the
        // old countdown/hourly target until it next fires. When other
        // widgets remain this re-anchors to midnight; when none do,
        // super.onDisabled already cancelled the alarm.
        if (SerieeWidgetProvider.hasAnyWidgetPlaced(context)) {
            SerieeWidgetProvider.scheduleRefresh(context)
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
            context, R.layout.widget_countdown, appWidgetManager, appWidgetId, palette,
            minH = 100f, maxH = 160f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val data = WidgetData.countdown(snapshot.items, System.currentTimeMillis(), pinnedId = snapshot.countdownItemId)
        // Hunt4 H: record the target AND re-arm immediately — the
        // shared scheduleRefresh callers run before render, so without
        // this the alarm stayed at midnight and the hours readout
        // never ticked. Under a day the alarm also fires hourly.
        if (data != null) SerieeWidgetProvider.noteCountdownTarget(data.targetAt)
        SerieeWidgetProvider.scheduleRefresh(context)
        setEmpty(views, data == null, R.id.widget_empty, R.id.countdown_content)
        if (data == null) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        val item = data.item
        views.setImageViewBitmap(
            R.id.countdown_poster,
            posterBitmap(context, item, palette, dpPx(context, 64f), dpPx(context, 96f)),
        )
        views.setTextColor(R.id.countdown_title, palette.text.toArgb())
        views.setTextColor(R.id.countdown_sub, palette.muted.toArgb())
        views.setTextColor(R.id.countdown_days, palette.primaryForeground.toArgb())
        views.setTextColor(R.id.countdown_days_label, palette.muted.toArgb())
        views.setTextViewText(R.id.countdown_title, item.title)
        val dateText = DateFormat.getDateFormat(context).format(Date(data.targetAt))
        val season = item.nextEpisodeSeason
        val subText = if (season != null) {
            context.getString(R.string.widget_countdown_season, season, dateText)
        } else {
            dateText
        }
        views.setTextViewText(R.id.countdown_sub, subText)
        val days = data.daysLeft.toInt()
        val hours = data.hoursLeft.toInt()
        if (days >= 1) {
            views.setTextViewText(R.id.countdown_days, days.toString())
            val daysLabel = context.resources.getQuantityString(R.plurals.widget_days_left, days, days)
            views.setTextViewText(
                R.id.countdown_days_label,
                if (hours > 0) {
                    daysLabel + " · " + context.resources.getQuantityString(R.plurals.widget_hours_left, hours, hours)
                } else {
                    daysLabel
                },
            )
        } else {
            // Under a day the widget counts hours; the big number switches unit.
            views.setTextViewText(R.id.countdown_days, hours.toString())
            views.setTextViewText(
                R.id.countdown_days_label,
                context.resources.getQuantityString(R.plurals.widget_hours_left, hours, hours),
            )
        }
        views.setOnClickPendingIntent(R.id.countdown_content, detailPendingIntent(context, item.id))
        views.setContentDescription(
            R.id.countdown_content,
            context.getString(R.string.widget_countdown_row_description, item.title, subText),
        )
        return views
    }
}
