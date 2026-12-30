package com.seriee.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.content.FileProvider
import com.seriee.app.data.Insights
import com.seriee.app.R
import com.seriee.app.ShareFiles
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F8: Render the Insights summary as a shareable 1080x1350 stats card image
 * and open the system share sheet with it. Rendering and PNG compression run
 * on IO (issue #194); only the share sheet launch touches the main thread.
 */
suspend fun shareStatsCard(context: Context, insights: Insights) {
    val file = withContext(Dispatchers.IO) { renderStatsCardFile(context, insights) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.insights_share_intent_text))
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(com.seriee.app.shareChooser(intent, context.getString(R.string.insights_share_button)))
    }
}

private fun renderStatsCardFile(context: Context, insights: Insights): File {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val bg = Paint().apply {
        shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            Color.rgb(24, 24, 38), Color.rgb(58, 36, 92), Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

    val title = Paint().apply {
        color = Color.WHITE
        textSize = 84f
        isFakeBoldText = true
        isAntiAlias = true
    }
    val label = Paint().apply {
        color = Color.rgb(190, 190, 210)
        textSize = 44f
        isAntiAlias = true
    }
    val value = Paint().apply {
        color = Color.WHITE
        textSize = 64f
        isFakeBoldText = true
        isAntiAlias = true
    }

    canvas.drawText("Seriee", 72f, 150f, title)
    canvas.drawText(context.getString(R.string.insights_share_card_title), 72f, 225f, label)

    val seriesHours = insights.seriesEstimatedMinutes / 60
    val movieHours = insights.movieEstimatedMinutes / 60
    val rows = listOf(
        context.getString(R.string.insights_share_library_titles) to insights.totalTitles.toString(),
        context.getString(R.string.insights_share_series_episodes) to insights.watchedEpisodes.toString(),
        context.getString(R.string.insights_share_series_time) to
            context.getString(R.string.insights_share_hours_value, seriesHours),
        context.getString(R.string.insights_share_movies_watched) to insights.moviesWatched.toString(),
        context.getString(R.string.insights_share_movie_time) to
            context.getString(R.string.insights_share_hours_value, movieHours),
        context.getString(R.string.insights_share_completed_titles) to insights.completedTitles.toString(),
        context.getString(R.string.insights_share_completion_rate) to "${insights.completionRate}%",
        context.getString(R.string.insights_share_average_rating) to if (insights.ratedTitles > 0) {
            context.getString(R.string.insights_share_rating_value, insights.averageRating)
        } else "—"
    )
    var y = 380f
    rows.forEach { (k, v) ->
        canvas.drawText(k, 72f, y, label)
        canvas.drawText(v, 72f, y + 78f, value)
        y += 168f
    }

    val file = ShareFiles.uniqueFile(
        File(context.cacheDir, "shared"), "seriee-stats", "png"
    )
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    bitmap.recycle()
    return file
}

/** Colours for the Wrapped share card, taken from the active theme palette. */
data class WrappedCardColors(
    val background: Int,
    val accent: Int,
    val text: Int,
    val muted: Int
)

/**
 * Render the yearly Wrapped recap as a shareable 1080x1350 image card in
 * the active theme's colours and open the system share sheet (issue #398).
 * Same IO/main split as [shareStatsCard].
 */
suspend fun shareWrappedCard(
    context: Context,
    wrapped: com.seriee.app.data.YearWrapped,
    colors: WrappedCardColors
) {
    val file = withContext(Dispatchers.IO) { renderWrappedCardFile(context, wrapped, colors) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(
            Intent.EXTRA_TEXT,
            context.getString(R.string.wrapped_share_intent_text, wrapped.year)
        )
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(
            com.seriee.app.shareChooser(intent, context.getString(R.string.wrapped_share_image))
        )
    }
}

/** Plain-text Wrapped summary for the text share sheet. */
fun wrappedShareText(context: Context, wrapped: com.seriee.app.data.YearWrapped): String {
    val lines = mutableListOf(
        context.getString(R.string.wrapped_share_text_title, wrapped.year),
        context.getString(R.string.wrapped_share_text_episodes, wrapped.episodes),
        context.getString(R.string.wrapped_share_text_movies, wrapped.movies),
        context.getString(
            R.string.wrapped_share_text_hours, wrapped.estimatedMinutes / 60f
        ),
        context.getString(R.string.wrapped_share_text_streak, wrapped.longestStreakDays),
        context.getString(R.string.wrapped_share_text_completed, wrapped.completedTitles)
    )
    wrapped.topTitles.firstOrNull()?.let { top ->
        lines += context.getString(R.string.wrapped_share_text_top_title, top.label)
    }
    wrapped.topGenres.firstOrNull()?.let { top ->
        lines += context.getString(R.string.wrapped_share_text_top_genre, top.label)
    }
    if (wrapped.ratedTitles > 0) {
        lines += context.getString(
            R.string.wrapped_share_text_rating, wrapped.averageRating
        )
    }
    lines += context.getString(R.string.wrapped_share_text_footer)
    return lines.joinToString("\n")
}

private fun renderWrappedCardFile(
    context: Context,
    wrapped: com.seriee.app.data.YearWrapped,
    colors: WrappedCardColors
): File {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val bg = Paint().apply {
        shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            colors.background, colors.accent, Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

    val title = Paint().apply {
        color = colors.text
        textSize = 84f
        isFakeBoldText = true
        isAntiAlias = true
    }
    val label = Paint().apply {
        color = colors.muted
        textSize = 44f
        isAntiAlias = true
    }
    val value = Paint().apply {
        color = colors.text
        textSize = 64f
        isFakeBoldText = true
        isAntiAlias = true
    }

    canvas.drawText("Seriee", 72f, 150f, title)
    canvas.drawText(
        context.getString(R.string.wrapped_card_title, wrapped.year), 72f, 225f, label
    )

    val rows = mutableListOf(
        context.getString(R.string.wrapped_stat_episodes) to wrapped.episodes.toString(),
        context.getString(R.string.wrapped_stat_movies) to wrapped.movies.toString(),
        context.getString(R.string.wrapped_stat_hours) to
            context.getString(
                R.string.insights_hours_value,
                String.format(
                    context.resources.configuration.locales.get(0),
                    "%.1f",
                    wrapped.estimatedMinutes / 60f,
                ),
            ),
        context.getString(R.string.wrapped_stat_streak) to
            context.getString(R.string.wrapped_days_value, wrapped.longestStreakDays),
        context.getString(R.string.wrapped_stat_completed) to wrapped.completedTitles.toString(),
        context.getString(R.string.wrapped_stat_rating) to if (wrapped.ratedTitles > 0) {
            context.getString(R.string.insights_share_rating_value, wrapped.averageRating)
        } else "—"
    )
    wrapped.topTitles.firstOrNull()?.let { top ->
        rows += context.getString(R.string.wrapped_top_title) to ellipsize(top.label, value, width - 144f)
    }
    wrapped.topGenres.firstOrNull()?.let { top ->
        rows += context.getString(R.string.wrapped_top_genre) to ellipsize(top.label, value, width - 144f)
    }

    // Budget: 8 rows from y=340 at a 118px step put the last value
    // baseline at 340 + 7*118 + 72 = 1238, leaving room for descenders
    // inside the 1350px canvas (the old 360/132 step drew it at 1356).
    var y = 340f
    rows.take(8).forEach { (k, v) ->
        canvas.drawText(k, 72f, y, label)
        canvas.drawText(v, 72f, y + 72f, value)
        y += 118f
    }

    val file = ShareFiles.uniqueFile(
        File(context.cacheDir, "shared"), "seriee-wrapped-${wrapped.year}", "png"
    )
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    bitmap.recycle()
    return file
}

/** Truncates [text] with an ellipsis so it fits [maxWidth] in [paint]. */
private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 0 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
    return text.substring(0, end).trimEnd() + "…"
}
