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
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.ChallengeId
import com.seriee.app.data.EarnedBadge
import java.io.File
import java.io.FileOutputStream
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shareable 1080x1350 badge-collection card (issue #416), rendered
 * like the stats card: drawing and PNG compression on IO, only the
 * share sheet launch on the main thread.
 */
suspend fun shareBadgeCard(context: Context, badges: List<EarnedBadge>) {
    val file = withContext(Dispatchers.IO) { renderBadgeCardFile(context, badges) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.challenges_share_intent_text))
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(
            com.seriee.app.shareChooser(intent, context.getString(R.string.challenges_share_badges))
        )
    }
}

private fun renderBadgeCardFile(context: Context, badges: List<EarnedBadge>): File {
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
        textSize = 56f
        isFakeBoldText = true
        isAntiAlias = true
    }

    canvas.drawText("Seriee", 72f, 150f, title)
    canvas.drawText(context.getString(R.string.challenges_share_card_title), 72f, 225f, label)
    canvas.drawText(
        context.getString(R.string.challenges_share_card_count, badges.size),
        72f, 330f, value
    )

    val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
    var y = 460f
    badges.take(7).forEach { badge ->
        canvas.drawText(context.getString(badgeTitleRes(badge.id)), 72f, y, value)
        canvas.drawText(badge.month.format(monthFormat), 72f, y + 62f, label)
        y += 128f
    }

    val file = ShareFiles.uniqueFile(File(context.cacheDir, "shared"), "seriee-badges", "png")
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    bitmap.recycle()
    return file
}

private fun badgeTitleRes(id: ChallengeId): Int = when (id) {
    ChallengeId.FinishSeason -> R.string.challenge_finish_season
    ChallengeId.NewGenre -> R.string.challenge_new_genre
    ChallengeId.Streak7 -> R.string.challenge_streak7
    ChallengeId.Rate5 -> R.string.challenge_rate5
    ChallengeId.MovieNight -> R.string.challenge_movie_night
    ChallengeId.Episodes30 -> R.string.challenge_episodes30
    ChallengeId.ActiveDays10 -> R.string.challenge_active_days10
}
