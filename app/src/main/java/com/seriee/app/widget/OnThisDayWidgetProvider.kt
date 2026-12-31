package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R

/** Widget 11 — a watch anniversary from the history, with rating and saved comment. */
class OnThisDayWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_onthisday, appWidgetManager, appWidgetId, palette,
            minH = 100f, maxH = 180f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val data = WidgetData.onThisDay(snapshot.items, snapshot.history, System.currentTimeMillis())
        setEmpty(views, data == null, R.id.widget_empty, R.id.onthisday_content)
        if (data == null) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        val item = data.item
        views.setTextColor(R.id.onthisday_kicker, palette.muted.toArgb())
        views.setTextColor(R.id.onthisday_title, palette.text.toArgb())
        views.setTextColor(R.id.onthisday_stars, palette.primaryForeground.toArgb())
        views.setTextColor(R.id.onthisday_comment, palette.muted.toArgb())
        views.setTextViewText(
            R.id.onthisday_kicker,
            if (data.isFirstWatch) {
                context.getString(R.string.widget_onthisday_first)
            } else {
                val years = context.resources.getQuantityString(
                    R.plurals.widget_years_ago, data.yearsAgo, data.yearsAgo,
                )
                context.getString(R.string.widget_onthisday_finished, years)
            },
        )
        views.setTextViewText(R.id.onthisday_title, (item?.title ?: data.event.title).take(120))
        views.setContentDescription(R.id.onthisday_content, item?.title ?: data.event.title)

        val rating = item?.rating ?: 0
        views.setViewVisibility(R.id.onthisday_stars, if (rating in 1..5) View.VISIBLE else View.GONE)
        if (rating in 1..5) {
            views.setTextViewText(R.id.onthisday_stars, "★".repeat(rating) + "☆".repeat(5 - rating))
        }
        val comment = item?.shareComment?.takeIf { it.isNotBlank() }
        views.setViewVisibility(R.id.onthisday_comment, if (comment != null) View.VISIBLE else View.GONE)
        if (comment != null) {
            views.setTextViewText(R.id.onthisday_comment, context.getString(R.string.widget_onthisday_quote, comment))
        }
        if (item != null) {
            views.setImageViewBitmap(
                R.id.onthisday_poster,
                posterBitmap(context, item, palette, dpPx(context, 56f), dpPx(context, 84f)),
            )
            views.setOnClickPendingIntent(R.id.onthisday_content, detailPendingIntent(context, item.id))
        } else {
            views.setViewVisibility(R.id.onthisday_poster, View.GONE)
            views.setOnClickPendingIntent(R.id.onthisday_content, openAppPendingIntent(context))
        }
        return views
    }
}
