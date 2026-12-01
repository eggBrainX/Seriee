package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R

/** Widget 12 — posters of the five most recently watched titles. */
class PosterWallWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_wall, appWidgetManager, appWidgetId, palette,
            minH = 100f, maxH = 180f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val wall = WidgetData.posterWall(snapshot.items, snapshot.history)
        setEmpty(views, wall.isEmpty(), R.id.widget_empty, R.id.wall_content)
        if (wall.isEmpty()) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        views.setTextColor(R.id.wall_caption, palette.text.toArgb())
        views.setTextColor(R.id.wall_hint, palette.muted.toArgb())
        val posterIds = intArrayOf(
            R.id.wall_poster_0, R.id.wall_poster_1, R.id.wall_poster_2,
            R.id.wall_poster_3, R.id.wall_poster_4,
        )
        for (i in posterIds.indices) {
            val item = wall.getOrNull(i)
            if (item == null) {
                views.setViewVisibility(posterIds[i], View.GONE)
                continue
            }
            views.setViewVisibility(posterIds[i], View.VISIBLE)
            views.setImageViewBitmap(
                posterIds[i],
                posterBitmap(context, item, palette, dpPx(context, 56f), dpPx(context, 84f)),
            )
            views.setOnClickPendingIntent(posterIds[i], detailPendingIntent(context, item.id))
            views.setContentDescription(posterIds[i], item.title)
        }
        views.setOnClickPendingIntent(R.id.wall_caption, openAppPendingIntent(context))
        views.setOnClickPendingIntent(R.id.wall_hint, openAppPendingIntent(context))
        return views
    }
}
