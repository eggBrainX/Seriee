package com.seriee.app.ui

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
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.insights_share_button)))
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
