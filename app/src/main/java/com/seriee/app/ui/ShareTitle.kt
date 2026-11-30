package com.seriee.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import coil.ImageLoader
import coil.request.ImageRequest
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
/**
 * Renders ONE title as a share card (1080x1350 PNG) and opens the system
 * share sheet with it.
 *
 * The poster fills the whole card; the title, status, rating, progress and
 * the title's comment ([MediaItem.shareComment]) sit over a dark gradient at
 * the bottom. The status chip and the progress bar take their accent colour
 * from the poster itself (see [dominantAccentColor]). Minimal mode keeps
 * only the poster, the title and the progress.
 */
suspend fun shareTitleCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    full: Boolean
) {
    val poster = loadPosterBitmap(context, item.poster)
    val bitmap = renderShareTitleCard(context, item, profileName, poster, full)
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val file = File(dir, "seriee-title-${item.id.hashCode()}.png")
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, item.title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_card_share)))
}

/** Best-effort poster decode: Coil for remote/local URIs, direct file decode as fallback. */
private suspend fun loadPosterBitmap(context: Context, poster: String): Bitmap? {
    if (poster.isBlank()) return null
    val fromFile = runCatching {
        val f = File(poster)
        if (f.isFile) BitmapFactory.decodeFile(f.absolutePath) else null
    }.getOrNull()
    if (fromFile != null) return fromFile
    return runCatching {
        val loader = ImageLoader(context)
        val request = ImageRequest.Builder(context)
            .data(poster)
            .allowHardware(false)
            .build()
        (loader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()
}

/** Samples a poster down to a 24x24 grid of pixels for the accent picker. */
private fun samplePosterPixels(poster: Bitmap): IntArray {
    val scaled = Bitmap.createScaledBitmap(poster, 24, 24, true)
    val pixels = IntArray(24 * 24)
    scaled.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (scaled !== poster) scaled.recycle()
    return pixels
}

fun renderShareTitleCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    poster: Bitmap?,
    full: Boolean
): Bitmap {
    val width = 1080
    val height = 1350
    val margin = 64f
    val contentWidth = width - margin * 2
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val filterPaint = Paint().apply {
        isFilterBitmap = true
        isAntiAlias = true
    }

    val accent = if (poster != null) {
        dominantAccentColor(samplePosterPixels(poster))
    } else {
        SHARE_ACCENT_FALLBACK
    }

    // --- Background: the poster full-bleed, or a gradient with the initial.
    if (poster != null) {
        // Cover the whole card; anchor the crop towards the top so faces
        // (usually in the upper two thirds of a portrait poster) survive.
        val scale = maxOf(
            width.toFloat() / poster.width,
            height.toFloat() / poster.height
        )
        val dw = poster.width * scale
        val dh = poster.height * scale
        val dx = (width - dw) / 2f
        val dy = -(dh - height) * 0.30f
        canvas.drawBitmap(poster, null, RectF(dx, dy, dx + dw, dy + dh), filterPaint)
    } else {
        val bg = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                Color.rgb(24, 24, 38), Color.rgb(58, 36, 92), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
        val initialPaint = TextPaint().apply {
            color = Color.argb(90, 255, 255, 255)
            textSize = 420f
            isFakeBoldText = true
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            item.title.trim().take(1).uppercase().ifBlank { "?" },
            width / 2f,
            height * 0.42f,
            initialPaint
        )
    }

    // --- Scrims: a light one under the header, a deep one under the info.
    val topScrim = Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, 240f,
            Color.argb(110, 10, 8, 24), Color.argb(0, 10, 8, 24), Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), 240f, topScrim)
    val bottomScrim = Paint().apply {
        shader = LinearGradient(
            0f, 470f, 0f, height.toFloat(),
            intArrayOf(
                Color.argb(0, 16, 13, 30),
                Color.argb(150, 16, 13, 30),
                Color.argb(246, 16, 13, 30)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 470f, width.toFloat(), height.toFloat(), bottomScrim)

    // --- Header: the app mark + the profile name (or "Seriee").
    val mark = BitmapFactory.decodeResource(context.resources, R.drawable.ic_seriee_mark)
    if (mark != null) {
        val scaledMark = Bitmap.createScaledBitmap(mark, 64, 64, true)
        canvas.drawBitmap(scaledMark, margin, 50f, filterPaint)
    }
    val namePaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 44f
        isFakeBoldText = true
        isAntiAlias = true
        setShadowLayer(6f, 0f, 2f, Color.argb(140, 0, 0, 0))
    }
    val who = if (full) profileName.trim().ifBlank { "Seriee" } else "Seriee"
    canvas.drawText(who, margin + 84f, 102f, namePaint)

    // --- Paints for the info block.
    val titlePaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 84f
        isFakeBoldText = true
        isAntiAlias = true
        setShadowLayer(8f, 0f, 3f, Color.argb(120, 0, 0, 0))
    }
    val metaPaint = TextPaint().apply {
        color = Color.rgb(203, 198, 226)
        textSize = 38f
        isAntiAlias = true
    }
    val bodyPaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 44f
        isAntiAlias = true
    }
    val chipPaint = TextPaint().apply {
        textSize = 34f
        isFakeBoldText = true
        isAntiAlias = true
    }
    val commentPaint = TextPaint().apply {
        color = Color.rgb(38, 32, 54)
        textSize = 42f
        isAntiAlias = true
    }

    // --- Measure the bottom block, then draw it anchored to the bottom.
    val titleLayout = StaticLayout.Builder
        .obtain(item.title, 0, item.title.length, titlePaint, contentWidth.toInt())
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setMaxLines(2)
        .setEllipsize(android.text.TextUtils.TruncateAt.END)
        .build()

    val metaText = if (full) {
        val parts = mutableListOf<String>()
        item.releaseDate?.let { millis ->
            val cal = Calendar.getInstance().apply { timeInMillis = millis }
            parts += cal.get(Calendar.YEAR).toString()
        }
        parts += context.getString(item.type.labelRes)
        parts += item.tags.take(2)
        parts.joinToString(" • ")
    } else {
        ""
    }

    val progressText = if (item.type == MediaType.Movie) {
        if (item.watchedEpisodes > 0) context.getString(R.string.movie_watched)
        else context.getString(R.string.movie_not_watched)
    } else {
        val activeSeason = item.effectiveSeasons.firstOrNull { it.currentEp < it.totalEp }
            ?: item.effectiveSeasons.lastOrNull()
        val activeNumber = activeSeason?.number
        if (activeNumber != null) {
            context.getString(
                R.string.share_series_progress_season,
                activeNumber.toInt(), item.watchedEpisodes, item.totalEpisodes, item.percent
            )
        } else {
            context.getString(
                R.string.share_series_progress,
                item.watchedEpisodes, item.totalEpisodes, item.percent
            )
        }
    }

    val commentLayout = if (full && item.shareComment.isNotBlank()) {
        val comment = item.shareComment.take(52)
        StaticLayout.Builder
            .obtain(comment, 0, comment.length, commentPaint, (contentWidth - 56).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
    } else {
        null
    }

    val chipsHeight = if (full) 58f else 0f
    val metaHeight = if (metaText.isNotBlank()) 46f else 0f
    val commentHeight = if (commentLayout != null) commentLayout.height + 44f else 0f
    // title + gap + progress line + gap + bar
    var blockHeight = titleLayout.height + 26f + 52f + 16f + 16f
    if (full) blockHeight += chipsHeight + 22f
    if (metaHeight > 0f) blockHeight += metaHeight + 14f
    if (commentLayout != null) blockHeight += commentHeight + 26f

    var y = height - 60f - blockHeight

    // Chips row: status in the poster accent, rating on translucent white.
    if (full) {
        fun drawChip(x: Float, text: String, bg: Int, fg: Int): Float {
            chipPaint.color = fg
            val tw = chipPaint.measureText(text)
            val rect = RectF(x, y, x + tw + 52f, y + 58f)
            val fill = Paint().apply { color = bg; isAntiAlias = true }
            canvas.drawRoundRect(rect, 29f, 29f, fill)
            canvas.drawText(text, x + 26f, y + 41f, chipPaint)
            return rect.right
        }
        val accentLuminance = (0.299 * Color.red(accent) + 0.587 * Color.green(accent) +
            0.114 * Color.blue(accent)) / 255.0
        val onAccent = if (accentLuminance > 0.62) Color.rgb(26, 22, 44) else Color.WHITE
        var chipX = drawChip(
            margin, context.getString(item.status.labelRes), accent, onAccent
        )
        if (item.rating > 0) {
            drawChip(chipX + 18f, "★ ${item.rating}/5", Color.argb(46, 255, 255, 255), Color.WHITE)
        }
        y += chipsHeight + 22f
    }

    // Title.
    canvas.save()
    canvas.translate(margin, y)
    titleLayout.draw(canvas)
    canvas.restore()
    y += titleLayout.height

    // Meta line: year • type • tags.
    if (metaHeight > 0f) {
        y += 14f
        canvas.drawText(metaText, margin, y + 38f, metaPaint)
        y += metaHeight
    }

    // Progress line + bar (the bar takes the poster accent).
    y += 26f
    canvas.drawText(progressText, margin, y + 44f, bodyPaint)
    y += 52f + 16f
    val barBg = Paint().apply { color = Color.argb(52, 255, 255, 255); isAntiAlias = true }
    val barRect = RectF(margin, y, width - margin, y + 16f)
    canvas.drawRoundRect(barRect, 8f, 8f, barBg)
    if (item.fraction > 0f) {
        val barFill = Paint().apply { color = accent; isAntiAlias = true }
        val fillWidth = (barRect.width() * item.fraction.coerceIn(0f, 1f)).coerceAtLeast(16f)
        val fillRect = RectF(barRect.left, barRect.top, barRect.left + fillWidth, barRect.bottom)
        canvas.drawRoundRect(fillRect, 8f, 8f, barFill)
    }
    y += 16f

    // The saved comment as a quote pill.
    if (commentLayout != null) {
        y += 26f
        val bubblePaint = Paint().apply {
            color = Color.argb(242, 255, 255, 255)
            isAntiAlias = true
        }
        val bubble = RectF(margin, y, width - margin, y + commentHeight)
        canvas.drawRoundRect(bubble, 28f, 28f, bubblePaint)
        canvas.save()
        canvas.translate(bubble.left + 28f, bubble.top + 22f)
        commentLayout.draw(canvas)
        canvas.restore()
    }

    return bitmap
}
