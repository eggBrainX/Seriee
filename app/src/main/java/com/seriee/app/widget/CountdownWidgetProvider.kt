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
        // Let the shared refresh arm at the countdown target when it
        // lands before midnight (see SerieeWidgetProvider.scheduleRefresh).
        SerieeWidgetProvider.noteCountdownTarget(data?.targetAt ?: 0L)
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
        views.setTextViewText(
            R.id.countdown_sub,
            if (season != null) {
                context.getString(R.string.widget_countdown_season, season, dateText)
            } else {
                dateText
            },
        )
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
        return views
    }
}
