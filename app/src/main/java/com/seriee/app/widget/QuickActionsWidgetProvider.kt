package com.seriee.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.R

/**
 * Widget 6 — shortcut bar. Each button opens MainActivity with a
 * `widget_dest` extra (search / add / calendar / stats) that SerieeApp
 * routes to the matching tab or the add form.
 */
class QuickActionsWidgetProvider : SerieeWidgetBase() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val palette = snapshot.palette
        val views = baseViews(
            context, R.layout.widget_actions, appWidgetManager, appWidgetId, palette,
            minH = 56f, maxH = 90f,
        )
        val circle = widgetSurface(
            widthPx = dpPx(context, 44f),
            heightPx = dpPx(context, 44f),
            fill = palette.card.toArgb(),
            border = palette.border.toArgb(),
            borderPx = if (palette.isNeoBrutalist) 2f * renderDensity(context) else 1f * renderDensity(context),
            // Theme silhouette: Metro square, Cyber chamfered via the
            // small radius, Neo 8dp tile, else the round shortcut.
            radiusPx = dpPx(
                context,
                when {
                    palette.isMetro -> 0f
                    palette.isNeoBrutalist -> 8f
                    palette.isCyber -> 6f
                    else -> 22f
                }
            ).toFloat(),
            shadow = if (palette.isNeoBrutalist) palette.border.toArgb() else null,
            shadowOffsetPx = if (palette.isNeoBrutalist) 2f * renderDensity(context) else 0f,
        )
        val actions = listOf(
            Triple(R.id.action_search, R.id.action_search_bg, "search"),
            Triple(R.id.action_add, R.id.action_add_bg, "add"),
            Triple(R.id.action_calendar, R.id.action_calendar_bg, "calendar"),
            Triple(R.id.action_stats, R.id.action_stats_bg, "stats"),
        )
        val labelRes = intArrayOf(
            R.string.widget_actions_search, R.string.widget_actions_add,
            R.string.widget_actions_calendar, R.string.widget_actions_stats,
        )
        val labelIds = intArrayOf(
            R.id.action_search_label, R.id.action_add_label,
            R.id.action_calendar_label, R.id.action_stats_label,
        )
        val glyphIds = intArrayOf(
            R.id.action_search_glyph, R.id.action_add_glyph,
            R.id.action_calendar_glyph, R.id.action_stats_glyph,
        )
        for ((index, action) in actions.withIndex()) {
            views.setImageViewBitmap(action.second, circle)
            views.setTextColor(labelIds[index], palette.text.toArgb())
            // The "+" glyph is a text glyph (not an emoji), so tint it too.
            if (action.third == "add") views.setTextColor(glyphIds[index], palette.text.toArgb())
            views.setOnClickPendingIntent(action.first, openAppPendingIntent(context, dest = action.third))
            // Hunt4 H: explicit TalkBack label on the tap target.
            views.setContentDescription(action.first, context.getString(labelRes[index]))
        }
        return views
    }
}
