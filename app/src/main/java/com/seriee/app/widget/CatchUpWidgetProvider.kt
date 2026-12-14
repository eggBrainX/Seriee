package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import com.seriee.app.data.EpisodeProgressRules
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Widget 7 — episodes that aired in the last 7 days and are still unwatched. */
class CatchUpWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_catchup, appWidgetManager, appWidgetId, palette,
            minH = 100f, maxH = 200f,
        )
        views.setTextColor(R.id.catchup_title, palette.text.toArgb())
        views.setTextColor(R.id.catchup_count, palette.muted.toArgb())
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())
        views.setOnClickPendingIntent(R.id.catchup_header, openAppPendingIntent(context))

        val all = WidgetData.catchUp(snapshot.items, System.currentTimeMillis())
        val rows = all.take(rowCapacity(appWidgetManager, appWidgetId, rowDp = 52))
        views.setTextViewText(
            R.id.catchup_count,
            context.resources.getQuantityString(R.plurals.widget_episode_count, all.size, all.size),
        )

        val rowIds = intArrayOf(R.id.catchup_row_0, R.id.catchup_row_1, R.id.catchup_row_2)
        val bgIds = intArrayOf(R.id.catchup_row_bg_0, R.id.catchup_row_bg_1, R.id.catchup_row_bg_2)
        val posterIds = intArrayOf(R.id.catchup_poster_0, R.id.catchup_poster_1, R.id.catchup_poster_2)
        val titleIds = intArrayOf(R.id.catchup_item_title_0, R.id.catchup_item_title_1, R.id.catchup_item_title_2)
        val subIds = intArrayOf(R.id.catchup_item_sub_0, R.id.catchup_item_sub_1, R.id.catchup_item_sub_2)
        val incIds = intArrayOf(R.id.catchup_inc_0, R.id.catchup_inc_1, R.id.catchup_inc_2)
        val incBgIds = intArrayOf(R.id.catchup_inc_bg_0, R.id.catchup_inc_bg_1, R.id.catchup_inc_bg_2)
        val incTextIds = intArrayOf(R.id.catchup_inc_text_0, R.id.catchup_inc_text_1, R.id.catchup_inc_text_2)

        val rowBitmap = cardBitmap(palette, dpPx(context, 300f), dpPx(context, 50f), renderDensity(context))
        val buttonBitmap = accentBitmap(palette, dpPx(context, 44f), dpPx(context, 44f), renderDensity(context))
        val weekdayFormat = SimpleDateFormat("EEEE", Locale.getDefault())

        setEmpty(views, rows.isEmpty(), R.id.widget_empty, R.id.catchup_header)
        for (i in rowIds.indices) {
            val item = rows.getOrNull(i)
            if (item == null) {
                views.setViewVisibility(rowIds[i], View.GONE)
                continue
            }
            views.setViewVisibility(rowIds[i], View.VISIBLE)
            views.setImageViewBitmap(bgIds[i], rowBitmap)
            views.setImageViewBitmap(
                posterIds[i],
                posterBitmap(context, item, palette, dpPx(context, 30f), dpPx(context, 40f)),
            )
            views.setTextColor(titleIds[i], palette.text.toArgb())
            views.setTextColor(subIds[i], palette.muted.toArgb())
            views.setTextViewText(titleIds[i], item.title)
            // The already-aired episode, never the future nextEpisode
            // fallback that could label an unaired episode (issue #290).
            val aired = WidgetData.airedEpisodeOf(item, System.currentTimeMillis())
            val airedEpisode = aired?.episode ?: 0
            val airedAt = aired?.airAt ?: System.currentTimeMillis()
            val sub = context.getString(
                R.string.widget_catchup_row,
                airedEpisode,
                weekdayFormat.format(Date(airedAt)),
            )
            views.setTextViewText(subIds[i], sub)
            views.setContentDescription(rowIds[i], context.getString(R.string.widget_row_description, item.title, sub))
            views.setOnClickPendingIntent(rowIds[i], detailPendingIntent(context, item.id))

            val canIncrement = EpisodeProgressRules.canIncrement(item)
            views.setViewVisibility(incIds[i], if (canIncrement) View.VISIBLE else View.GONE)
            if (canIncrement) {
                views.setImageViewBitmap(incBgIds[i], buttonBitmap)
                views.setTextColor(incTextIds[i], palette.onPrimary.toArgb())
                views.setOnClickPendingIntent(incIds[i], incrementPendingIntent(context, item.id))
                views.setContentDescription(
                    incIds[i],
                    context.getString(R.string.widget_increment_description, item.title),
                )
            } else {
                views.setOnClickPendingIntent(incIds[i], null)
                views.setContentDescription(incIds[i], null)
            }
        }
        return views
    }
}
