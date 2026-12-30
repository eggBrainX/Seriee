package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tonight widget — today's unwatched episodes, watchable ones first,
 * with a one-tap +1 on rows that have already aired (issue #399).
 *
 * Lock redaction, theme mirroring (Custom extras, battery-saver AMOLED)
 * and the launch-token detail/increment intents all come from the shared
 * widget plumbing: a locked snapshot carries no items, so the widget
 * renders its neutral empty state and offers no +1.
 */
class TonightWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_tonight, appWidgetManager, appWidgetId, palette,
            minH = 110f, maxH = 220f,
        )
        views.setTextColor(R.id.tonight_title, palette.text.toArgb())
        views.setTextColor(R.id.tonight_day, palette.muted.toArgb())
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())
        views.setTextViewText(
            R.id.tonight_day,
            SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()),
        )
        views.setOnClickPendingIntent(R.id.tonight_header, openAppPendingIntent(context))

        val rows = WidgetData.tonight(snapshot.items, System.currentTimeMillis())
            .take(rowCapacity(appWidgetManager, appWidgetId, rowDp = 56))
        val rowIds = intArrayOf(R.id.tonight_row_0, R.id.tonight_row_1, R.id.tonight_row_2)
        val bgIds = intArrayOf(R.id.tonight_row_bg_0, R.id.tonight_row_bg_1, R.id.tonight_row_bg_2)
        val posterIds = intArrayOf(R.id.tonight_poster_0, R.id.tonight_poster_1, R.id.tonight_poster_2)
        val titleIds = intArrayOf(R.id.tonight_item_title_0, R.id.tonight_item_title_1, R.id.tonight_item_title_2)
        val subIds = intArrayOf(R.id.tonight_item_sub_0, R.id.tonight_item_sub_1, R.id.tonight_item_sub_2)
        val incIds = intArrayOf(R.id.tonight_inc_0, R.id.tonight_inc_1, R.id.tonight_inc_2)
        val incBgIds = intArrayOf(R.id.tonight_inc_bg_0, R.id.tonight_inc_bg_1, R.id.tonight_inc_bg_2)
        val incTextIds = intArrayOf(R.id.tonight_inc_text_0, R.id.tonight_inc_text_1, R.id.tonight_inc_text_2)
        val badgeIds = intArrayOf(R.id.tonight_badge_0, R.id.tonight_badge_1, R.id.tonight_badge_2)
        val badgeBgIds = intArrayOf(R.id.tonight_badge_bg_0, R.id.tonight_badge_bg_1, R.id.tonight_badge_bg_2)
        val badgeTextIds = intArrayOf(R.id.tonight_badge_text_0, R.id.tonight_badge_text_1, R.id.tonight_badge_text_2)

        val rowBitmap = cardBitmap(palette, dpPx(context, 300f), dpPx(context, 56f), renderDensity(context))
        val incBitmap = accentBitmap(palette, dpPx(context, 48f), dpPx(context, 48f), renderDensity(context))
        val badgeBitmap = accentBitmap(palette, dpPx(context, 52f), dpPx(context, 24f), renderDensity(context))
        val timeFormat = DateFormat.getTimeFormat(context)

        setEmpty(views, rows.isEmpty(), R.id.widget_empty, R.id.tonight_header)
        if (rows.isEmpty()) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
        }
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
                posterBitmap(context, row.item, palette, dpPx(context, 33f), dpPx(context, 44f)),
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
            views.setContentDescription(
                rowIds[i],
                context.getString(R.string.widget_row_description, row.item.title, sub),
            )
            views.setOnClickPendingIntent(rowIds[i], detailPendingIntent(context, row.item.id))

            // Aired + progress can advance: one-tap +1 through the shared
            // atomic, lock-aware increment receiver. Aired but already at
            // the total: NEW badge. Upcoming: neither — time is in the sub.
            views.setViewVisibility(incIds[i], if (row.canMarkWatched) View.VISIBLE else View.GONE)
            if (row.canMarkWatched) {
                views.setImageViewBitmap(incBgIds[i], incBitmap)
                views.setTextColor(incTextIds[i], palette.onPrimary.toArgb())
                views.setOnClickPendingIntent(incIds[i], incrementPendingIntent(context, row.item.id, row.season, row.episode))
                views.setContentDescription(
                    incIds[i],
                    context.getString(R.string.widget_increment_description, row.item.title),
                )
            } else {
                views.setOnClickPendingIntent(incIds[i], null)
                views.setContentDescription(incIds[i], null)
            }
            val showBadge = row.aired && !row.canMarkWatched
            views.setViewVisibility(badgeIds[i], if (showBadge) View.VISIBLE else View.GONE)
            if (showBadge) {
                views.setImageViewBitmap(badgeBgIds[i], badgeBitmap)
                views.setTextColor(badgeTextIds[i], palette.onPrimary.toArgb())
            }
        }
        return views
    }
}
