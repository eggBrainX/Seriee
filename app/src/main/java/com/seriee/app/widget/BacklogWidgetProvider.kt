package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R

/** Widget 9 — Plan to Watch totals: titles, episodes, and hours they represent. */
class BacklogWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_backlog, appWidgetManager, appWidgetId, palette,
            minW = 100f, maxW = 200f, minH = 100f, maxH = 180f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val backlog = WidgetData.backlog(snapshot.items)
        val empty = backlog.titles == 0
        setEmpty(views, empty, R.id.widget_empty, R.id.backlog_content)
        if (empty) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        views.setTextColor(R.id.backlog_count, palette.primaryForeground.toArgb())
        views.setTextColor(R.id.backlog_label, palette.muted.toArgb())
        views.setTextColor(R.id.backlog_line, palette.text.toArgb())
        views.setTextColor(R.id.backlog_evenings, palette.muted.toArgb())
        views.setTextViewText(R.id.backlog_count, backlog.titles.toString())
        views.setTextViewText(
            R.id.backlog_line,
            context.getString(R.string.widget_backlog_line, backlog.unwatchedEpisodes, backlog.estimatedHours),
        )
        views.setTextViewText(
            R.id.backlog_evenings,
            context.getString(R.string.widget_backlog_evenings, backlog.evenings),
        )
        views.setContentDescription(
            R.id.backlog_content,
            context.getString(R.string.widget_backlog_line, backlog.unwatchedEpisodes, backlog.estimatedHours),
        )
        views.setOnClickPendingIntent(R.id.backlog_content, openAppPendingIntent(context))
        return views
    }
}
