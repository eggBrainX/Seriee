package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.MediaType
import com.seriee.app.ui.SeriePalette

/** Widget 5 — the most recently active Watching title, with progress and +1. */
class ContinueWatchingWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_continue, appWidgetManager, appWidgetId, palette,
            minH = 100f, maxH = 180f,
        )
        views.setTextColor(R.id.widget_empty, palette.muted.toArgb())

        val item = WidgetData.continueWatching(snapshot.items, snapshot.history)
        setEmpty(views, item == null, R.id.widget_empty, R.id.continue_content)
        if (item == null) {
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPendingIntent(context))
            return views
        }
        views.setTextColor(R.id.continue_title, palette.text.toArgb())
        views.setTextColor(R.id.continue_name, palette.text.toArgb())
        views.setTextColor(R.id.continue_sub, palette.muted.toArgb())
        views.setTextColor(R.id.continue_last, palette.muted.toArgb())
        views.setTextColor(R.id.continue_inc_text, palette.onAccent.toArgb())
        views.setTextViewText(R.id.continue_name, item.title)
        views.setImageViewBitmap(
            R.id.continue_poster,
            posterBitmap(context, item, palette, dpPx(context, 48f), dpPx(context, 72f)),
        )
        val sub = if (item.type == MediaType.Movie) {
            context.getString(R.string.type_movie)
        } else {
            val season = item.effectiveSeasons.firstOrNull { it.number == item.season }
                ?: item.effectiveSeasons.lastOrNull()
            val nextEp = ((season?.currentEp ?: item.currentEp) + 1)
                .coerceAtMost(season?.totalEp ?: item.totalEp)
            context.getString(R.string.widget_episode_short, item.season, nextEp)
        }
        views.setTextViewText(R.id.continue_sub, sub)
        val lastAt = WidgetData.lastWatchedAt(snapshot.history, item.id) ?: item.updatedAt
        views.setTextViewText(
            R.id.continue_last,
            context.getString(
                R.string.widget_last_watched,
                DateUtils.getRelativeTimeSpanString(
                    lastAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                ).toString(),
            ),
        )
        views.setImageViewBitmap(
            R.id.continue_progress,
            progressBitmap(WidgetData.seasonFraction(item), palette, dpPx(context, 300f), dpPx(context, 8f)),
        )
        views.setOnClickPendingIntent(R.id.continue_content, detailPendingIntent(context, item.id))

        val canIncrement = EpisodeProgressRules.canIncrement(item)
        views.setViewVisibility(R.id.continue_inc, if (canIncrement) View.VISIBLE else View.GONE)
        if (canIncrement) {
            views.setImageViewBitmap(
                R.id.continue_inc_bg,
                accentBitmap(palette, dpPx(context, 44f), dpPx(context, 44f), renderDensity(context)),
            )
            views.setOnClickPendingIntent(R.id.continue_inc, incrementPendingIntent(context, item.id))
            views.setContentDescription(
                R.id.continue_inc,
                context.getString(R.string.widget_increment_description, item.title),
            )
        } else {
            views.setOnClickPendingIntent(R.id.continue_inc, null)
            views.setContentDescription(R.id.continue_inc, null)
        }
        return views
    }

    /** Rounded track + filled portion as a single bitmap (RemoteViews has no fractional widths). */
    private fun progressBitmap(fraction: Float, palette: SeriePalette, widthPx: Int, heightPx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
        val radius = heightPx / 2f
        paint.color = palette.border.toArgb()
        canvas.drawRoundRect(rect, radius, radius, paint)
        val fillWidth = widthPx * fraction.coerceIn(0f, 1f)
        if (fillWidth > 0f) {
            paint.color = palette.primary.toArgb()
            canvas.drawRoundRect(RectF(0f, 0f, fillWidth.coerceAtLeast(heightPx.toFloat()), heightPx.toFloat()), radius, radius, paint)
        }
        return bitmap
    }
}
