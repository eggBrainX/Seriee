package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Widget 1 — episodes from the library that air today. */
class AiringTodayWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_airing, appWidgetManager, appWidgetId, palette,
            minH = 100f, maxH = 200f,
        )
        views.setTextColor(R.id.airing_title, palette.text.toArgb())
        views.setTextColor(R.id.airing_day, palette.muted.toArgb())
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())
        views.setTextViewText(
            R.id.airing_day,
            SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()),
        )
        views.setOnClickPendingIntent(R.id.airing_header, openAppPendingIntent(context))

        val rows = WidgetData.airingToday(snapshot.items, System.currentTimeMillis())
            .take(rowCapacity(appWidgetManager, appWidgetId, rowDp = 52))
        val rowIds = intArrayOf(R.id.airing_row_0, R.id.airing_row_1, R.id.airing_row_2)
        val bgIds = intArrayOf(R.id.airing_row_bg_0, R.id.airing_row_bg_1, R.id.airing_row_bg_2)
        val posterIds = intArrayOf(R.id.airing_poster_0, R.id.airing_poster_1, R.id.airing_poster_2)
        val titleIds = intArrayOf(R.id.airing_item_title_0, R.id.airing_item_title_1, R.id.airing_item_title_2)
        val subIds = intArrayOf(R.id.airing_item_sub_0, R.id.airing_item_sub_1, R.id.airing_item_sub_2)
        val badgeIds = intArrayOf(R.id.airing_badge_0, R.id.airing_badge_1, R.id.airing_badge_2)
        val badgeBgIds = intArrayOf(R.id.airing_badge_bg_0, R.id.airing_badge_bg_1, R.id.airing_badge_bg_2)
        val badgeTextIds = intArrayOf(R.id.airing_badge_text_0, R.id.airing_badge_text_1, R.id.airing_badge_text_2)

        val rowBitmap = cardBitmap(palette, dpPx(context, 300f), dpPx(context, 50f), renderDensity(context))
        val badgeBitmap = accentBitmap(palette, dpPx(context, 52f), dpPx(context, 24f), renderDensity(context))
        val timeFormat = DateFormat.getTimeFormat(context)
        val now = System.currentTimeMillis()

        setEmpty(views, rows.isEmpty(), R.id.widget_empty, R.id.airing_header)
        for (i in rowIds.indices) {
            val row = rows.getOrNull(i)
            if (row == null) {
                views.setViewVisibility(rowIds[i], View.GONE)
                continue
            }
            views.setViewVisibility(rowIds[i], View.VISIBLE)
            views.setImageViewBitmap(bgIds[i], rowBitmap)
            views.setImageViewBitmap(
                posterIds[i],
                posterBitmap(context, row.item, palette, dpPx(context, 30f), dpPx(context, 40f)),
            )
            views.setTextColor(titleIds[i], palette.text.toArgb())
            views.setTextColor(subIds[i], palette.muted.toArgb())
            views.setTextViewText(titleIds[i], row.item.title)
            val sub = context.getString(
                R.string.widget_airing_row,
                context.getString(R.string.widget_episode_short, row.season, row.episode),
                timeFormat.format(Date(row.airAt)),
            )
            views.setTextViewText(subIds[i], sub)
            views.setContentDescription(rowIds[i], context.getString(R.string.widget_row_description, row.item.title, sub))
            views.setOnClickPendingIntent(rowIds[i], detailPendingIntent(context, row.item.id))
            // "NEW" once the episode's air time has passed today.
            val aired = row.airAt <= now
            views.setViewVisibility(badgeIds[i], if (aired) View.VISIBLE else View.GONE)
            if (aired) {
                views.setImageViewBitmap(badgeBgIds[i], badgeBitmap)
                views.setTextColor(badgeTextIds[i], palette.onPrimary.toArgb())
            }
        }
        return views
    }
}
