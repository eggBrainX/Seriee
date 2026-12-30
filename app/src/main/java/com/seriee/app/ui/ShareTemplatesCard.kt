package com.seriee.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.JustFinished
import com.seriee.app.data.MediaType
import com.seriee.app.data.MonthlyTopTitle
import com.seriee.app.data.PosterStore
import com.seriee.app.debug.AppLogger
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Round-3 share templates (issue #424): "Just finished" and
 * "Top 5 this month" cards. Unlike the fixed-gradient stats card these
 * render from the active [SeriePalette], so the shared image matches the
 * theme the user is looking at. Both share as image + caption text through
 * the same unique-file / ClipData-grant path as the per-title card.
 */

private const val CARD_WIDTH = 1080
private const val CARD_HEIGHT = 1350
private const val MARGIN = 72f

/** Shares the Just finished card for [finished]. Returns false on failure. */
suspend fun shareJustFinishedCard(
    context: Context,
    finished: JustFinished,
    palette: SeriePalette
): Boolean {
    val bitmap = withContext(Dispatchers.Default) {
        renderJustFinishedCard(context, finished, palette, loadTemplatePoster(context, finished.item.poster))
    }
    val caption = buildJustFinishedCaption(context, finished)
    return shareTemplateBitmap(context, bitmap, caption, "seriee-just-finished")
}

/** Shares the Top 5 this month card. Returns false on failure. */
suspend fun shareTopMonthCard(
    context: Context,
    top: List<MonthlyTopTitle>,
    monthLabel: String,
    palette: SeriePalette
): Boolean {
    val bitmap = withContext(Dispatchers.Default) {
        renderTopMonthCard(context, top, monthLabel, palette)
    }
    val caption = buildTopMonthCaption(context, top, monthLabel)
    return shareTemplateBitmap(context, bitmap, caption, "seriee-top-month")
}

/** Caption shared alongside the Just finished image. */
fun buildJustFinishedCaption(context: Context, finished: JustFinished): String {
    val item = finished.item
    val lines = mutableListOf(
        context.getString(R.string.share_template_just_finished_caption, item.title)
    )
    if (item.rating > 0) {
        lines += context.getString(R.string.share_caption_rating, item.rating)
    }
    lines += context.getString(R.string.share_caption_via)
    val hashtag = titleHashtag(item.title)
    lines += if (hashtag.isNotBlank()) "#$hashtag #Seriee" else "#Seriee"
    return lines.joinToString("\n")
}

/** Caption shared alongside the Top 5 this month image. */
fun buildTopMonthCaption(
    context: Context,
    top: List<MonthlyTopTitle>,
    monthLabel: String
): String {
    val lines = mutableListOf(
        context.getString(R.string.share_template_top_month_caption, monthLabel)
    )
    top.forEachIndexed { index, entry ->
        lines += "${index + 1}. ${entry.title}"
    }
    lines += context.getString(R.string.share_caption_via)
    lines += "#Seriee"
    return lines.joinToString("\n")
}

private suspend fun shareTemplateBitmap(
    context: Context,
    bitmap: Bitmap,
    caption: String,
    prefix: String
): Boolean {
    return try {
        val file = withContext(Dispatchers.IO) {
            val target = ShareFiles.uniqueFile(File(context.cacheDir, "shared"), prefix, "png")
            FileOutputStream(target).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    "Could not encode the share card"
                }
            }
            target
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            clipData = ClipData.newUri(
                context.contentResolver,
                context.getString(R.string.share_card_share),
                uri
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = com.seriee.app.shareChooser(
            intent, context.getString(R.string.share_card_share)
        ).apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        withContext(Dispatchers.Main) { context.startActivity(chooser) }
        true
    } catch (e: Exception) {
        AppLogger.w("ShareTemplates", "Could not share the template card", e)
        false
    } finally {
        bitmap.recycle()
    }
}

/** Best-effort poster decode, same trust rules as the per-title card. */
private suspend fun loadTemplatePoster(context: Context, poster: String): Bitmap? {
    val source = sharePosterSource(
        poster,
        if (PosterStore.isLocalPath(poster)) PosterStore.fileFor(context, poster) else null
    ) ?: return null
    if (source is File) {
        // Hunt4 H: bounds-first sampled decode. Legacy/restored local
        // posters can be multi-megapixel; a full decode for a 360x540
        // panel could OOM the share render.
        decodeSampledTemplatePoster(source)?.let { return it }
    }
    return runCatching {
        val request = ImageRequest.Builder(context)
            .data(source)
            .allowHardware(false)
            // Panel is 360x540; 2x headroom, never the full remote size.
            .size(720, 1080)
            .build()
        (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()
}

/** Sampled local decode sized for the 360x540 poster panel (2x headroom). */
private fun decodeSampledTemplatePoster(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 720 && bounds.outHeight / (sample * 2) >= 540) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}

private fun paint(color: Int, size: Float, bold: Boolean = false) = TextPaint().apply {
    this.color = color
    textSize = size
    isAntiAlias = true
    if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
}

private fun drawCardBackground(canvas: Canvas, palette: SeriePalette) {
    val gradient = palette.gradient
    val bg = Paint().apply {
        if (gradient != null && gradient.size >= 2) {
            shader = LinearGradient(
                0f, 0f, CARD_WIDTH.toFloat(), CARD_HEIGHT.toFloat(),
                gradient.first().toArgb(), gradient.last().toArgb(), Shader.TileMode.CLAMP
            )
        } else {
            color = palette.bg.toArgb()
        }
    }
    canvas.drawRect(0f, 0f, CARD_WIDTH.toFloat(), CARD_HEIGHT.toFloat(), bg)
    // Accent rule under the header, echoing the active theme.
    val rule = Paint().apply { color = palette.primary.toArgb(); isAntiAlias = true }
    canvas.drawRoundRect(RectF(MARGIN, 252f, MARGIN + 120f, 264f), 6f, 6f, rule)
}

private fun drawCardHeader(canvas: Canvas, palette: SeriePalette, heading: String, sub: String) {
    canvas.drawText("Seriee", MARGIN, 140f, paint(palette.text.toArgb(), 72f, bold = true))
    canvas.drawText(
        TextUtils.ellipsize(heading, paint(palette.primary.toArgb(), 54f, bold = true),
            CARD_WIDTH - MARGIN * 2, TextUtils.TruncateAt.END).toString(),
        MARGIN, 214f, paint(palette.primary.toArgb(), 54f, bold = true)
    )
    if (sub.isNotBlank()) {
        canvas.drawText(
            TextUtils.ellipsize(sub, paint(palette.muted.toArgb(), 40f),
                CARD_WIDTH - MARGIN * 2, TextUtils.TruncateAt.END).toString(),
            MARGIN, 330f, paint(palette.muted.toArgb(), 40f)
        )
    }
}

private fun drawWrappedTitle(
    canvas: Canvas,
    text: String,
    x: Float,
    y: Float,
    width: Int,
    color: Int,
    size: Float
): Float {
    val layout = StaticLayout.Builder
        .obtain(text, 0, text.length, paint(color, size, bold = true), width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setMaxLines(3)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()
    canvas.save()
    canvas.translate(x, y)
    layout.draw(canvas)
    canvas.restore()
    return y + layout.height
}

private fun renderJustFinishedCard(
    context: Context,
    finished: JustFinished,
    palette: SeriePalette,
    poster: Bitmap?
): Bitmap {
    val item = finished.item
    val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawCardBackground(canvas, palette)
    val dateLabel = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(finished.finishedAt))
    drawCardHeader(
        canvas, palette,
        context.getString(R.string.share_template_just_finished_title),
        dateLabel
    )

    // Poster panel on the right; gradient + initial fallback without artwork.
    val posterRect = RectF(CARD_WIDTH - MARGIN - 360f, 400f, CARD_WIDTH - MARGIN, 940f)
    val panel = Paint().apply { color = palette.card.toArgb(); isAntiAlias = true }
    canvas.drawRoundRect(posterRect, 28f, 28f, panel)
    if (poster != null && poster.width > 0 && poster.height > 0) {
        val scale = maxOf(
            posterRect.width() / poster.width,
            posterRect.height() / poster.height
        )
        val srcW = (posterRect.width() / scale).toInt().coerceAtMost(poster.width)
        val srcH = (posterRect.height() / scale).toInt().coerceAtMost(poster.height)
        val src = Rect(
            (poster.width - srcW) / 2, (poster.height - srcH) / 2,
            (poster.width + srcW) / 2, (poster.height + srcH) / 2
        )
        canvas.save()
        val clip = android.graphics.Path().apply {
            addRoundRect(posterRect, 28f, 28f, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clip)
        canvas.drawBitmap(poster, src, posterRect, Paint().apply { isAntiAlias = true })
        canvas.restore()
    } else {
        val initial = item.title.trim().firstOrNull()?.uppercase() ?: "S"
        val initialPaint = paint(palette.primary.toArgb(), 180f, bold = true).apply {
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            initial, posterRect.centerX(), posterRect.centerY() + 64f, initialPaint
        )
    }

    val textWidth = (posterRect.left - MARGIN - 40f).toInt()
    var y = drawWrappedTitle(canvas, item.title, MARGIN, 410f, textWidth, palette.text.toArgb(), 76f)

    if (item.rating > 0) {
        val stars = "★".repeat(item.rating) + "☆".repeat(5 - item.rating)
        canvas.drawText(stars, MARGIN, y + 84f, paint(palette.star.toArgb(), 64f))
        y += 84f
    }

    val meta = mutableListOf<String>()
    meta += context.getString(item.type.labelRes)
    if (item.type == MediaType.Movie) {
        if (item.rewatchCount > 0) {
            meta += context.getString(R.string.share_template_rewatch_count, item.rewatchCount)
        }
    } else {
        meta += context.getString(
            R.string.share_template_episodes_count, item.watchedEpisodes
        )
    }
    item.tags.take(2).forEach { meta += it }
    var metaY = y + 96f
    for (line in meta) {
        canvas.drawText(
            TextUtils.ellipsize(line, paint(palette.muted.toArgb(), 42f),
                textWidth.toFloat(), TextUtils.TruncateAt.END).toString(),
            MARGIN, metaY, paint(palette.muted.toArgb(), 42f)
        )
        metaY += 62f
    }

    canvas.drawText(
        context.getString(R.string.share_template_finished_badge),
        MARGIN, CARD_HEIGHT - 96f,
        paint(palette.primary.toArgb(), 44f, bold = true)
    )
    return bitmap
}

private fun renderTopMonthCard(
    context: Context,
    top: List<MonthlyTopTitle>,
    monthLabel: String,
    palette: SeriePalette
): Bitmap {
    val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawCardBackground(canvas, palette)
    drawCardHeader(
        canvas, palette,
        context.getString(R.string.share_template_top_month_title),
        monthLabel
    )

    // Budget the rows above the footer (baseline CARD_HEIGHT - 96):
    // derive the step from the row count so the last row's detail line
    // can never draw over the footer text.
    val rowCount = minOf(top.size, 5)
    val footerBaseline = CARD_HEIGHT - 96f
    val rowStep = if (rowCount > 1) {
        ((footerBaseline - 24f) - 420f - 150f) / (rowCount - 1).toFloat()
            .coerceAtMost(178f)
    } else {
        178f
    }
    var y = 420f
    top.take(5).forEachIndexed { index, entry ->
        val rowRect = RectF(MARGIN, y, CARD_WIDTH - MARGIN, y + 150f)
        val rowPaint = Paint().apply { color = palette.card.toArgb(); isAntiAlias = true }
        canvas.drawRoundRect(rowRect, 24f, 24f, rowPaint)

        val badgePaint = Paint().apply { color = palette.primary.toArgb(); isAntiAlias = true }
        canvas.drawCircle(MARGIN + 64f, y + 75f, 44f, badgePaint)
        val rankPaint = paint(palette.onPrimary.toArgb(), 52f, bold = true).apply {
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText((index + 1).toString(), MARGIN + 64f, y + 94f, rankPaint)

        val titleX = MARGIN + 140f
        val titleWidth = CARD_WIDTH - titleX - MARGIN - 24f
        canvas.drawText(
            TextUtils.ellipsize(entry.title, paint(palette.text.toArgb(), 52f, bold = true),
                titleWidth, TextUtils.TruncateAt.END).toString(),
            titleX, y + 72f, paint(palette.text.toArgb(), 52f, bold = true)
        )
        val detail = if (entry.type == MediaType.Movie) {
            context.getString(R.string.share_template_movie_watches, entry.watchedCount)
        } else {
            context.getString(R.string.share_template_episodes_count, entry.watchedCount)
        } + if (entry.rating > 0) "  ·  ★ ${entry.rating}/5" else ""
        canvas.drawText(detail, titleX, y + 126f, paint(palette.muted.toArgb(), 40f))
        y += rowStep
    }

    canvas.drawText(
        context.getString(R.string.share_caption_via),
        MARGIN, CARD_HEIGHT - 96f,
        paint(palette.muted.toArgb(), 40f)
    )
    return bitmap
}
