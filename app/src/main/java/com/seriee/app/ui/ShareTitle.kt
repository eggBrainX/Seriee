package com.seriee.app.ui

import android.content.ClipData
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
import android.graphics.text.LineBreaker
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.MediaItem
import com.seriee.app.data.PosterStore
import com.seriee.app.debug.AppLogger
import com.seriee.app.data.MediaType
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/** Layouts for the per-title share card, chosen in the detail dialog. */
enum class ShareCardMode(@StringRes val labelRes: Int) {
    Full(R.string.share_card_full),
    Minimal(R.string.share_card_minimal),
    Quote(R.string.share_card_quote),
    Square(R.string.share_card_square),
    Clean(R.string.share_card_clean),
    Milestone(R.string.share_card_milestone),
    Receipt(R.string.share_card_receipt),
    Magazine(R.string.share_card_magazine)
}

/**
 * A rendered share card plus its caption and the cached PNG, ready to preview
 * and then share.
 */
class PreparedShareCard(
    val bitmap: Bitmap,
    val caption: String,
    val item: MediaItem,
    val mode: ShareCardMode,
    val file: File
)

/**
 * Renders the card and builds its caption without sharing yet (preview step).
 *
 * Rendering and PNG compression are heavy, so both run off the main thread;
 * [PreparedShareCard.file] is written now and reused when the user confirms.
 */
suspend fun prepareShareCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    mode: ShareCardMode
): PreparedShareCard {
    val bitmap = withContext(Dispatchers.Default) {
        val poster = loadPosterBitmap(context, item.poster)
        renderShareTitleCard(context, item, profileName, poster, mode)
    }
    val caption = buildShareCaption(context, item)
    val file = withContext(Dispatchers.IO) {
        writeShareCardFile(context, item, mode, bitmap)
    }
    return PreparedShareCard(bitmap, caption, item, mode, file)
}

private fun writeShareCardFile(
    context: Context,
    item: MediaItem,
    mode: ShareCardMode,
    bitmap: Bitmap
): File {
    // Unique name per prepared card: a fixed per-title name would let a
    // previous recipient re-read a newer card through the old grant.
    val file = ShareFiles.uniqueFile(
        File(context.cacheDir, "shared"),
        "seriee-title-${item.id.hashCode()}-${mode.name.lowercase()}",
        "png"
    )
    FileOutputStream(file).use { out ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
            "Could not encode the share card"
        }
    }
    return file
}

/**
 * Opens the share sheet with an already prepared card (no rendering here).
 * Returns false instead of crashing when the file can no longer be shared
 * or no activity can take it, so the caller can tell the user (issue #347).
 * The URI grant rides in [ClipData] as well as the flag, which is what lets
 * it propagate through the chooser to the app the user picks.
 */
fun sharePreparedCard(context: Context, prepared: PreparedShareCard): Boolean {
    return try {
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", prepared.file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, prepared.caption)
            clipData = ClipData.newUri(
                context.contentResolver,
                context.getString(R.string.share_card_share),
                uri
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(
            intent, context.getString(R.string.share_card_share)
        ).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        true
    } catch (e: Exception) {
        AppLogger.w("ShareCard", "Could not open the share sheet", e)
        false
    }
}

/** One-shot convenience: render and share immediately, without a preview. */
suspend fun shareTitleCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    mode: ShareCardMode
) {
    sharePreparedCard(context, prepareShareCard(context, item, profileName, mode))
}

/**
 * What to load the share-card poster from (issue #347). Uploaded posters are
 * stored as relative `posters/...` paths and must be resolved through
 * [PosterStore.fileFor] exactly like `Poster()` does; handing Coil (or
 * `File`) the raw relative path silently missed, so those cards fell back
 * to gradient + initials. Returns a [File] for a local poster, the URL for
 * a remote one, or null when there is nothing loadable.
 */
internal fun sharePosterSource(poster: String, localFile: File?): Any? = when {
    poster.isBlank() -> null
    PosterStore.isLocalPath(poster) -> localFile
    PosterStore.isRemoteUrl(poster) -> poster
    // Absolute/content/file values are never rendered (#334/#355): a
    // crafted backup or import must not point the decoder at a raw path.
    else -> null
}

/**
 * Largest poster decode the share card needs: cards render at
 * 1080x1350 with the poster full-bleed, so anything beyond that is
 * memory the canvas immediately scales away (hunt7 B).
 */
internal const val SHARE_CARD_POSTER_WIDTH = 1080
internal const val SHARE_CARD_POSTER_HEIGHT = 1350

/**
 * Power-of-two sample size keeping the decoded poster at or above
 * the card size class while never decoding full-size: a legacy /
 * restored multi-megapixel poster decoded whole could OOM the card
 * render. Pure so the bound is unit-tested.
 */
internal fun sharePosterSampleSize(width: Int, height: Int): Int {
    if (width <= 0 || height <= 0) return 1
    var sample = 1
    // Bound total pixels AND the long edge (hunt8 C16): long-edge
    // alone let a near-square poster decode ~2700x2700 (~29 MB) for
    // a 1080x1350 card. Keep doubling while the next sample still
    // covers the card's pixel count, or its long edge is still at
    // least twice the card height (thin panoramas).
    val cardPixels = SHARE_CARD_POSTER_WIDTH.toLong() * SHARE_CARD_POSTER_HEIGHT
    while (sample < (1 shl 20)) {
        val nextWidth = width / (sample * 2)
        val nextHeight = height / (sample * 2)
        val nextPixels = nextWidth.toLong() * nextHeight
        if (nextPixels >= cardPixels ||
            maxOf(nextWidth, nextHeight) >= SHARE_CARD_POSTER_HEIGHT * 2
        ) {
            sample *= 2
        } else {
            break
        }
    }
    return sample
}

/** Bounds-first sampled decode sized for the share card. */
private fun decodeSharePosterFile(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sharePosterSampleSize(bounds.outWidth, bounds.outHeight)
    }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}

/** Best-effort poster decode from [sharePosterSource], sampled/bounded. */
private suspend fun loadPosterBitmap(context: Context, poster: String): Bitmap? {
    val source = sharePosterSource(
        poster,
        if (PosterStore.isLocalPath(poster)) PosterStore.fileFor(context, poster) else null
    ) ?: return null
    if (source is File) {
        val fromFile = runCatching { decodeSharePosterFile(source) }.getOrNull()
        if (fromFile != null) return fromFile
    }
    return runCatching {
        val request = ImageRequest.Builder(context)
            .data(source)
            .size(SHARE_CARD_POSTER_WIDTH, SHARE_CARD_POSTER_HEIGHT)
            .allowHardware(false)
            .build()
        (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()
}

/** The text shared alongside the card image: title, status and progress, the
 * rating and the saved comment when present, and a title hashtag. */
fun buildShareCaption(context: Context, item: MediaItem): String {
    val statusLine = context.getString(item.status.labelRes) + " · " +
        shareProgressText(context, item)
    return assembleShareCaption(
        title = item.title,
        statusLine = statusLine,
        ratingLine = if (item.rating > 0) {
            context.getString(R.string.share_caption_rating, item.rating)
        } else {
            null
        },
        commentLine = item.shareComment.trim().takeIf { it.isNotBlank() }
            ?.let { context.getString(R.string.share_caption_comment, it) },
        viaLine = context.getString(R.string.share_caption_via),
        hashtag = titleHashtag(item.title)
    )
}

/** "Angel Beats!" -> "AngelBeats" (letters and digits only). */
fun titleHashtag(title: String): String = title.filter { it.isLetterOrDigit() }

/** Pure caption assembly, kept separate from [Context] so it is unit-testable. */
fun assembleShareCaption(
    title: String,
    statusLine: String,
    ratingLine: String?,
    commentLine: String?,
    viaLine: String,
    hashtag: String
): String {
    val lines = mutableListOf(title, statusLine)
    if (ratingLine != null) lines += ratingLine
    if (commentLine != null) lines += commentLine
    lines += viaLine
    lines += if (hashtag.isNotBlank()) "#$hashtag #Seriee" else "#Seriee"
    return lines.joinToString("\n")
}

/** The one-line progress summary shared by the card renderers and the caption. */
private fun shareProgressText(context: Context, item: MediaItem): String {
    return if (item.type == MediaType.Movie) {
        if (item.watchedEpisodes > 0) context.getString(R.string.movie_watched)
        else context.getString(R.string.movie_not_watched)
    } else {
        val activeSeason = item.effectiveSeasons.firstOrNull { it.currentEp < it.totalEp }
            ?: item.effectiveSeasons.lastOrNull()
        val activeNumber = activeSeason?.number
        if (activeNumber != null && item.effectiveSeasons.size > 1) {
            // Multi-season (issue #372): the numbers are all-seasons
            // totals, so the season is a separate segment instead of a
            // prefix that reads as that season's own progress.
            context.getString(
                R.string.share_series_progress_overall_season,
                activeNumber.toInt(), item.watchedEpisodes, item.totalEpisodes, item.percent
            )
        } else if (activeNumber != null) {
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
}

/** Meta parts shared by several modes: year (when known), type, up to two tags. */
private fun metaParts(context: Context, item: MediaItem): List<String> {
    val parts = mutableListOf<String>()
    item.releaseDate?.let { millis ->
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        parts += cal.get(Calendar.YEAR).toString()
    }
    parts += context.getString(item.type.labelRes)
    parts += item.tags.take(2)
    return parts
}

/** Samples a poster down to a 24x24 grid of pixels for the accent picker. */
private fun samplePosterPixels(poster: Bitmap): IntArray {
    val scaled = Bitmap.createScaledBitmap(poster, 24, 24, true)
    val pixels = IntArray(24 * 24)
    scaled.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (scaled !== poster) scaled.recycle()
    return pixels
}

private fun posterAccent(poster: Bitmap?): Int =
    if (poster != null) dominantAccentColor(samplePosterPixels(poster)) else SHARE_ACCENT_FALLBACK

private fun staticLayout(
    text: String,
    paint: TextPaint,
    width: Int,
    maxLines: Int,
    align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
    hyphenate: Boolean = false
): StaticLayout = StaticLayout.Builder
    .obtain(text, 0, text.length, paint, width)
    .setAlignment(align)
    .setMaxLines(maxLines)
    .setEllipsize(TextUtils.TruncateAt.END)
    .apply {
        if (hyphenate) {
            // Narrow columns (Magazine) can otherwise split a long title
            // mid-word, e.g. "Apothecar / y"; hyphenation breaks it cleanly.
            setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
            setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
        }
    }
    .build()

/**
 * Title layout that always shows the whole title: shrink the text until it fits
 * [maxLines] without ellipsizing, instead of cutting long names off.
 */
private fun fittedTitleLayout(
    text: String,
    paint: TextPaint,
    width: Int,
    maxLines: Int,
    minTextSize: Float,
    align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
    hyphenate: Boolean = false
): StaticLayout {
    // StaticLayout keeps the paint it was built with, so fit against a copy:
    // mutating the caller's paint would draw at the wrong size after fitting.
    val fittedPaint = TextPaint(paint)
    var size = fittedPaint.textSize
    var layout = staticLayout(text, fittedPaint, width, maxLines, align, hyphenate)
    while (layout.getEllipsisCount(layout.lineCount - 1) > 0 && size > minTextSize) {
        size -= 2f
        fittedPaint.textSize = size
        layout = staticLayout(text, fittedPaint, width, maxLines, align, hyphenate)
    }
    // Extremely long names still deserve to be fully visible, even if that
    // takes a few extra lines at the smallest size.
    if (layout.getEllipsisCount(layout.lineCount - 1) > 0) {
        fittedPaint.textSize = minTextSize
        layout = staticLayout(text, fittedPaint, width, maxLines + 4, align, hyphenate)
    }
    return layout
}

/** Single-line text that never runs past the right margin of the card. */
private fun ellipsize(text: String, paint: TextPaint, width: Int): String =
    TextUtils.ellipsize(text, paint, width.toFloat(), TextUtils.TruncateAt.END).toString()

private fun drawStar(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
    val path = android.graphics.Path()
    for (i in 0 until 10) {
        val ang = -Math.PI / 2 + i * Math.PI / 5
        val rad = if (i % 2 == 0) r else r * 0.45f
        val px = cx + (rad * cos(ang)).toFloat()
        val py = cy + (rad * sin(ang)).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    canvas.drawPath(path, paint)
}

/** Poster full-bleed (cover, anchored towards the top), or the gradient +
 * initial fallback when there is no poster. Drawn inside [clip] when given. */
private fun drawPosterBackground(
    canvas: Canvas,
    poster: Bitmap?,
    title: String,
    width: Int,
    height: Int,
    clip: RectF? = null
) {
    val filterPaint = Paint().apply {
        isFilterBitmap = true
        isAntiAlias = true
    }
    val region = clip ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
    val save = if (clip != null) canvas.save() else null
    if (clip != null) canvas.clipRect(clip)
    if (poster != null) {
        val scale = maxOf(
            region.width() / poster.width,
            region.height() / poster.height
        )
        val dw = poster.width * scale
        val dh = poster.height * scale
        val dx = region.left + (region.width() - dw) / 2f
        val dy = region.top - (dh - region.height()) * 0.30f
        canvas.drawBitmap(poster, null, RectF(dx, dy, dx + dw, dy + dh), filterPaint)
    } else {
        val bg = Paint().apply {
            shader = LinearGradient(
                region.left, region.top, region.right, region.bottom,
                Color.rgb(24, 24, 38), Color.rgb(58, 36, 92), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(region, bg)
        val initialPaint = TextPaint().apply {
            color = Color.argb(90, 255, 255, 255)
            textSize = 420f
            isFakeBoldText = true
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            title.trim().take(1).uppercase().ifBlank { "?" },
            region.centerX(),
            region.top + region.height() * 0.42f,
            initialPaint
        )
    }
    if (save != null) canvas.restoreToCount(save)
}

/** Light scrim under the header plus the deep scrim the info block sits on. */
private fun drawCardScrims(canvas: Canvas, width: Int, height: Int) {
    val topScrim = Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, 240f,
            Color.argb(110, 10, 8, 24), Color.argb(0, 10, 8, 24), Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), 240f, topScrim)
    val scrimStart = height * 0.35f
    val bottomScrim = Paint().apply {
        shader = LinearGradient(
            0f, scrimStart, 0f, height.toFloat(),
            intArrayOf(
                Color.argb(0, 16, 13, 30),
                Color.argb(150, 16, 13, 30),
                Color.argb(246, 16, 13, 30)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, scrimStart, width.toFloat(), height.toFloat(), bottomScrim)
}

/** The app mark + name header used by the poster modes. */
private fun drawCardHeader(canvas: Canvas, context: Context, who: String) {
    val filterPaint = Paint().apply {
        isFilterBitmap = true
        isAntiAlias = true
    }
    val mark = BitmapFactory.decodeResource(context.resources, R.drawable.ic_seriee_mark)
    if (mark != null) {
        val scaledMark = Bitmap.createScaledBitmap(mark, 64, 64, true)
        canvas.drawBitmap(scaledMark, 64f, 50f, filterPaint)
    }
    val namePaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 44f
        isFakeBoldText = true
        isAntiAlias = true
        setShadowLayer(6f, 0f, 2f, Color.argb(140, 0, 0, 0))
    }
    canvas.drawText(who, 148f, 102f, namePaint)
}

/**
 * Renders ONE title as a share card PNG in the chosen [mode].
 *
 * Most modes use the poster as a full-bleed background with the info over a
 * dark gradient at the bottom; the status chip and the progress bar take
 * their accent colour from the poster itself (see [dominantAccentColor]).
 * Quote makes the title's comment ([MediaItem.shareComment]) the hero over a
 * blurred poster, Receipt prints a paper watch receipt (no poster), Magazine
 * splits poster and an editorial panel, Clean is the poster alone with a
 * small watermark, and Square is the minimal layout at 1080x1080.
 */
fun renderShareTitleCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    poster: Bitmap?,
    mode: ShareCardMode
): Bitmap = when (mode) {
    ShareCardMode.Full -> renderPortraitCard(context, item, profileName, poster, full = true, height = 1350)
    ShareCardMode.Minimal -> renderPortraitCard(context, item, profileName, poster, full = false, height = 1350)
    ShareCardMode.Square -> renderPortraitCard(context, item, profileName, poster, full = false, height = 1080)
    ShareCardMode.Milestone -> renderMilestoneCard(context, item, profileName, poster)
    ShareCardMode.Quote -> renderQuoteCard(context, item, profileName, poster)
    ShareCardMode.Clean -> renderCleanCard(context, item, poster)
    ShareCardMode.Receipt -> renderReceiptCard(context, item)
    ShareCardMode.Magazine -> renderMagazineCard(context, item, poster)
}

/** Full / Minimal / Square: poster full-bleed, info block anchored to the bottom. */
private fun renderPortraitCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    poster: Bitmap?,
    full: Boolean,
    height: Int
): Bitmap {
    val width = 1080
    val margin = 64f
    val contentWidth = width - margin * 2
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val accent = posterAccent(poster)

    drawPosterBackground(canvas, poster, item.title, width, height)
    drawCardScrims(canvas, width, height)
    val who = if (full) profileName.trim().ifBlank { "Seriee" } else "Seriee"
    drawCardHeader(canvas, context, who)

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

    val titleLayout = fittedTitleLayout(item.title, titlePaint, contentWidth.toInt(), 3, 34f)
    val metaText = if (full) metaParts(context, item).joinToString(" • ") else ""
    val progressText = shareProgressText(context, item)
    val commentLayout = if (full && item.shareComment.isNotBlank()) {
        staticLayout(item.shareComment.take(52), commentPaint, (contentWidth - 56).toInt(), 2)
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
        val onAccent = shareChipTextColor(accent)
        var chipX = drawChip(margin, context.getString(item.status.labelRes), accent, onAccent)
        if (item.rating > 0) {
            drawChip(chipX + 18f, "★ ${item.rating}/5", Color.argb(46, 255, 255, 255), Color.WHITE)
        }
        y += chipsHeight + 22f
    }

    canvas.save()
    canvas.translate(margin, y)
    titleLayout.draw(canvas)
    canvas.restore()
    y += titleLayout.height

    if (metaHeight > 0f) {
        y += 14f
        canvas.drawText(ellipsize(metaText, metaPaint, contentWidth.toInt()), margin, y + 38f, metaPaint)
        y += metaHeight
    }

    y += 26f
    canvas.drawText(ellipsize(progressText, bodyPaint, contentWidth.toInt()), margin, y + 44f, bodyPaint)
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

/** Milestone: the portrait card as a progress flex — giant percent, full bar. */
private fun renderMilestoneCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    poster: Bitmap?
): Bitmap {
    val width = 1080
    val height = 1350
    val margin = 64f
    val contentWidth = width - margin * 2
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val accent = posterAccent(poster)

    drawPosterBackground(canvas, poster, item.title, width, height)
    drawCardScrims(canvas, width, height)
    drawCardHeader(canvas, context, profileName.trim().ifBlank { "Seriee" })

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
    val percentPaint = TextPaint().apply {
        color = accent
        textSize = 92f
        isFakeBoldText = true
        isAntiAlias = true
    }

    val titleLayout = fittedTitleLayout(item.title, titlePaint, contentWidth.toInt(), 3, 34f)
    val metaText = metaParts(context, item).joinToString(" • ")
    val progressText = shareProgressText(context, item)
    val footText = buildString {
        if (item.rating > 0) append("★ ${item.rating}/5")
        if (item.shareComment.isNotBlank()) {
            if (isNotEmpty()) append(" — ")
            append("“").append(item.shareComment.take(52)).append("”")
        }
    }
    val footLayout = if (footText.isNotBlank()) {
        staticLayout(footText, TextPaint(bodyPaint).apply { textSize = 38f }, contentWidth.toInt(), 1)
    } else {
        null
    }

    // chips + title + meta + progress row (percent height) + bar + foot line
    var blockHeight = 58f + 22f + titleLayout.height + 14f + 46f + 26f + 92f + 16f + 16f
    if (footLayout != null) blockHeight += 26f + footLayout.height
    var y = height - 60f - blockHeight

    chipPaint.color = shareChipTextColor(accent)
    val statusText = context.getString(item.status.labelRes)
    val chipRect = RectF(margin, y, margin + chipPaint.measureText(statusText) + 52f, y + 58f)
    canvas.drawRoundRect(chipRect, 29f, 29f, Paint().apply { color = accent; isAntiAlias = true })
    canvas.drawText(statusText, margin + 26f, y + 41f, chipPaint)
    y += 58f + 22f

    canvas.save()
    canvas.translate(margin, y)
    titleLayout.draw(canvas)
    canvas.restore()
    y += titleLayout.height + 14f

    canvas.drawText(ellipsize(metaText, metaPaint, contentWidth.toInt()), margin, y + 38f, metaPaint)
    y += 46f + 26f

    val percentText = "${item.percent}%"
    val percentWidth = percentPaint.measureText(percentText)
    val progressWidth = (contentWidth - percentWidth - 24f).coerceAtLeast(80f).toInt()
    canvas.drawText(
        ellipsize(progressText, bodyPaint, progressWidth),
        margin, y + 62f, bodyPaint
    )
    canvas.drawText(
        percentText,
        width - margin - percentWidth,
        y + 80f,
        percentPaint
    )
    y += 92f + 16f

    val barBg = Paint().apply { color = Color.argb(52, 255, 255, 255); isAntiAlias = true }
    val barRect = RectF(margin, y, width - margin, y + 16f)
    canvas.drawRoundRect(barRect, 8f, 8f, barBg)
    if (item.fraction > 0f) {
        val fillWidth = (barRect.width() * item.fraction.coerceIn(0f, 1f)).coerceAtLeast(16f)
        val fillRect = RectF(barRect.left, barRect.top, barRect.left + fillWidth, barRect.bottom)
        canvas.drawRoundRect(fillRect, 8f, 8f, Paint().apply { color = accent; isAntiAlias = true })
    }
    y += 16f

    if (footLayout != null) {
        y += 26f
        canvas.save()
        canvas.translate(margin, y)
        footLayout.draw(canvas)
        canvas.restore()
    }

    return bitmap
}

/** Quote: the saved comment (or the title) as the hero over a blurred poster. */
private fun renderQuoteCard(
    context: Context,
    item: MediaItem,
    profileName: String,
    poster: Bitmap?
): Bitmap {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val accent = posterAccent(poster)
    val filterPaint = Paint().apply {
        isFilterBitmap = true
        isAntiAlias = true
    }

    if (poster != null) {
        // Cheap blur: shrink the poster right down, then scale it back up.
        val tiny = Bitmap.createScaledBitmap(poster, 90, 113, true)
        val blurred = Bitmap.createScaledBitmap(tiny, width, height, true)
        canvas.drawBitmap(blurred, 0f, 0f, filterPaint)
        canvas.drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint().apply { color = Color.argb(110, 10, 8, 24) }
        )
    } else {
        drawPosterBackground(canvas, null, item.title, width, height)
    }
    drawCardHeader(canvas, context, profileName.trim().ifBlank { "Seriee" })

    val comment = item.shareComment.trim()
    val heroText = if (comment.isNotBlank()) "“$comment”" else item.title
    val heroPaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 80f
        isFakeBoldText = true
        isAntiAlias = true
        setShadowLayer(10f, 0f, 4f, Color.argb(140, 0, 0, 0))
    }
    val heroLayout = fittedTitleLayout(
        heroText, heroPaint, width - 160, 5, 34f, Layout.Alignment.ALIGN_CENTER
    )
    val heroY = (height - heroLayout.height) / 2f - 130f
    canvas.save()
    canvas.translate(80f, heroY)
    heroLayout.draw(canvas)
    canvas.restore()

    var y = heroY + heroLayout.height + 52f
    val divider = RectF(width / 2f - 70f, y, width / 2f + 70f, y + 12f)
    canvas.drawRoundRect(divider, 6f, 6f, Paint().apply { color = accent; isAntiAlias = true })
    y += 12f + 40f

    if (comment.isNotBlank()) {
        val titlePaint = TextPaint().apply {
            color = Color.WHITE
            textSize = 54f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val titleLayout = fittedTitleLayout(
            item.title, titlePaint, width - 160, 3, 30f, Layout.Alignment.ALIGN_CENTER
        )
        canvas.save()
        canvas.translate(80f, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + 18f
    }

    val subPaint = TextPaint().apply {
        color = Color.rgb(203, 198, 226)
        textSize = 38f
        isAntiAlias = true
    }
    val subText = context.getString(item.status.labelRes) + " • " + shareProgressText(context, item)
    val subLayout = staticLayout(subText, subPaint, width - 160, 1, Layout.Alignment.ALIGN_CENTER)
    canvas.save()
    canvas.translate(80f, y)
    subLayout.draw(canvas)
    canvas.restore()
    y += subLayout.height + 30f

    if (item.rating > 0) {
        val ratingPaint = TextPaint().apply {
            color = Color.WHITE
            textSize = 44f
            isAntiAlias = true
        }
        val ratingText = "${item.rating}/5"
        val totalWidth = 50f + ratingPaint.measureText(ratingText)
        val startX = (width - totalWidth) / 2f
        drawStar(
            canvas, startX + 22f, y + 24f, 22f,
            Paint().apply { color = accent; isAntiAlias = true }
        )
        canvas.drawText(ratingText, startX + 50f, y + 40f, ratingPaint)
    }

    return bitmap
}

/** Clean: the poster alone with a small Seriee watermark. */
private fun renderCleanCard(context: Context, item: MediaItem, poster: Bitmap?): Bitmap {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val filterPaint = Paint().apply {
        isFilterBitmap = true
        isAntiAlias = true
    }
    if (poster != null) {
        drawPosterBackground(canvas, poster, item.title, width, height)
    } else {
        drawPosterBackground(canvas, null, item.title, width, height)
        val titlePaint = TextPaint().apply {
            color = Color.WHITE
            textSize = 84f
            isFakeBoldText = true
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
        val titleLayout = fittedTitleLayout(
            item.title, titlePaint, width - 160, 4, 34f, Layout.Alignment.ALIGN_CENTER
        )
        canvas.save()
        canvas.translate(80f, (height - titleLayout.height) / 2f)
        titleLayout.draw(canvas)
        canvas.restore()
    }
    val mark = BitmapFactory.decodeResource(context.resources, R.drawable.ic_seriee_mark)
    if (mark != null) {
        val scaledMark = Bitmap.createScaledBitmap(mark, 44, 44, true)
        canvas.drawBitmap(scaledMark, width - 196f, height - 92f, filterPaint)
    }
    val wmPaint = TextPaint().apply {
        color = Color.argb(235, 255, 255, 255)
        textSize = 34f
        isFakeBoldText = true
        isAntiAlias = true
        setShadowLayer(6f, 0f, 2f, Color.argb(140, 0, 0, 0))
    }
    canvas.drawText("Seriee", width - 140f, height - 58f, wmPaint)
    return bitmap
}

/** Receipt: a paper watch receipt — rows of stats, the comment, a barcode. */
private fun renderReceiptCard(context: Context, item: MediaItem): Bitmap {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val ink = Color.rgb(30, 27, 45)
    val grey = Color.rgb(110, 105, 125)
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply {
        color = Color.rgb(247, 243, 234)
    })
    val cx = width / 2f

    // Header: the mark in a dark rounded square, then the wordmark.
    val badge = RectF(cx - 46f, 70f, cx + 46f, 162f)
    canvas.drawRoundRect(badge, 20f, 20f, Paint().apply { color = ink; isAntiAlias = true })
    val mark = BitmapFactory.decodeResource(context.resources, R.drawable.ic_seriee_mark)
    if (mark != null) {
        val scaledMark = Bitmap.createScaledBitmap(mark, 64, 64, true)
        canvas.drawBitmap(
            scaledMark, cx - 32f, 84f,
            Paint().apply { isFilterBitmap = true; isAntiAlias = true }
        )
    }
    val wordPaint = TextPaint().apply {
        color = ink
        textSize = 44f
        isFakeBoldText = true
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("S E R I E E", cx, 240f, wordPaint)
    val subPaint = TextPaint().apply {
        color = grey
        textSize = 32f
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText(context.getString(R.string.share_receipt_title), cx, 292f, subPaint)

    val dashPaint = Paint().apply {
        color = Color.rgb(150, 145, 160)
        strokeWidth = 3f
    }
    fun dashedLine(y: Float) {
        var x = 70f
        while (x < width - 70f) {
            canvas.drawLine(x, y, x + 22f, y, dashPaint)
            x += 40f
        }
    }

    var y = 330f
    dashedLine(y)
    y += 26f

    val titlePaint = TextPaint().apply {
        color = ink
        textSize = 64f
        isFakeBoldText = true
        isAntiAlias = true
    }
    val titleLayout = fittedTitleLayout(
        item.title, titlePaint, width - 140, 4, 30f, Layout.Alignment.ALIGN_CENTER
    )
    canvas.save()
    canvas.translate(70f, y)
    titleLayout.draw(canvas)
    canvas.restore()
    y += titleLayout.height + 12f

    val metaPaint = TextPaint().apply {
        color = grey
        textSize = 34f
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText(
        ellipsize(metaParts(context, item).joinToString(" • "), metaPaint, width - 140),
        cx, y + 34f, metaPaint
    )
    y += 62f
    dashedLine(y)
    y += 44f
    val rowsTop = y

    val rows = mutableListOf<Pair<String, String>>()
    rows += context.getString(R.string.status_label) to context.getString(item.status.labelRes)
    if (item.type == MediaType.Series) {
        rows += context.getString(R.string.share_receipt_progress) to shareProgressText(context, item)
        if (item.watchedEpisodes > 0) {
            val perEpisode = if (item.episodeDurationMin > 0) item.episodeDurationMin else 24
            val totalMinutes = item.watchedEpisodes * perEpisode
            val timeText = if (totalMinutes >= 60) {
                context.getString(
                    R.string.share_receipt_watch_time_value, totalMinutes / 60, totalMinutes % 60
                )
            } else {
                context.getString(R.string.share_receipt_watch_time_minutes, totalMinutes)
            }
            rows += context.getString(R.string.share_receipt_watch_time) to timeText
        }
    }
    if (item.rating > 0) {
        rows += context.getString(R.string.share_receipt_rating) to
            context.getString(R.string.share_receipt_rating_value, item.rating)
    }
    if (item.type == MediaType.Series) {
        rows += context.getString(R.string.season) to item.effectiveSeasons.size.toString()
    }
    if (item.rewatchCount > 0) {
        rows += context.getString(R.string.share_receipt_rewatches) to
            context.getString(R.string.share_receipt_rewatches_value, item.rewatchCount)
    }

    val labelPaint = TextPaint().apply {
        color = Color.rgb(90, 86, 105)
        textSize = 40f
        isAntiAlias = true
    }
    val valuePaint = TextPaint().apply {
        color = ink
        textSize = 40f
        isFakeBoldText = true
        isAntiAlias = true
    }

    // Anchor the barcode and footer to the bottom, then let the rows share
    // whatever is left. With a long title, a comment and every stat row the
    // old fixed 74px step pushed the barcode and footer off the card.
    val thanksY = height - 70f
    val barcodeBottom = thanksY - 48f
    val barcodeTop = barcodeBottom - 110f
    val commentLayout = if (item.shareComment.isNotBlank()) {
        val commentPaint = TextPaint().apply {
            color = ink
            textSize = 42f
            isAntiAlias = true
            textSkewX = -0.18f
        }
        staticLayout(
            "“${item.shareComment.take(52)}”", commentPaint, width - 140, 2,
            Layout.Alignment.ALIGN_CENTER
        )
    } else {
        null
    }
    val commentTop = if (commentLayout != null) {
        barcodeTop - 34f - commentLayout.height
    } else {
        barcodeTop
    }
    val rowsBottom = commentTop - 34f
    val rowStep = ((rowsBottom - rowsTop) / rows.size).coerceIn(40f, 74f)
    y = rowsTop
    for ((label, value) in rows) {
        canvas.drawText(label, 70f, y + 40f, labelPaint)
        // Ellipsize the value into the space beside the label so a long
        // value can never draw over it (issue #372).
        val valueRoom = (width - 140 - labelPaint.measureText(label) - 24f)
            .toInt().coerceAtLeast(0)
        val shownValue = ellipsize(value, valuePaint, valueRoom)
        canvas.drawText(
            shownValue, width - 70f - valuePaint.measureText(shownValue), y + 40f, valuePaint
        )
        y += rowStep
    }
    dashedLine(y + 8f)

    if (commentLayout != null) {
        canvas.save()
        canvas.translate(70f, commentTop)
        commentLayout.draw(canvas)
        canvas.restore()
    }

    // A playful barcode, deterministic per title.
    val rnd = Random(item.id.hashCode().toLong())
    val barPaint = Paint().apply { color = ink }
    var bx = 190f
    val barWidths = intArrayOf(4, 6, 10, 14)
    val gapWidths = intArrayOf(6, 9, 13)
    while (bx < width - 190f) {
        val bw = barWidths[rnd.nextInt(barWidths.size)].toFloat()
        canvas.drawRect(bx, barcodeTop, bx + bw, barcodeBottom, barPaint)
        bx += bw + gapWidths[rnd.nextInt(gapWidths.size)]
    }
    val thanksPaint = TextPaint().apply {
        color = grey
        textSize = 30f
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText(context.getString(R.string.share_receipt_thanks), cx, thanksY, thanksPaint)

    return bitmap
}

/** Magazine: poster on the left, an editorial panel on the right. */
private fun renderMagazineCard(context: Context, item: MediaItem, poster: Bitmap?): Bitmap {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val accent = posterAccent(poster)
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply {
        color = Color.rgb(20, 17, 38)
    })
    drawPosterBackground(
        canvas, poster, item.title, width, height,
        clip = RectF(0f, 0f, 610f, height.toFloat())
    )

    val px = 664f
    val panelWidth = (width - 56 - px).toInt()
    var y = 84f

    val pickPaint = TextPaint().apply {
        color = accent
        textSize = 30f
        isFakeBoldText = true
        isAntiAlias = true
    }
    canvas.drawText(context.getString(R.string.share_magazine_pick), px, y + 30f, pickPaint)
    y += 66f

    val titlePaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 64f
        isFakeBoldText = true
        isAntiAlias = true
    }
    val titleLayout = fittedTitleLayout(
        item.title, titlePaint, panelWidth, 5, 30f, hyphenate = true
    )
    canvas.save()
    canvas.translate(px, y)
    titleLayout.draw(canvas)
    canvas.restore()
    y += titleLayout.height + 26f

    val metaPaint = TextPaint().apply {
        color = Color.rgb(203, 198, 226)
        textSize = 34f
        isAntiAlias = true
    }
    val metaLayout = staticLayout(
        metaParts(context, item).joinToString(" • "), metaPaint, panelWidth, 2
    )
    canvas.save()
    canvas.translate(px, y)
    metaLayout.draw(canvas)
    canvas.restore()
    y += metaLayout.height + 44f

    if (item.rating > 0) {
        val starPaint = Paint().apply { isAntiAlias = true }
        for (i in 0 until 5) {
            starPaint.color = if (i < item.rating) accent else Color.argb(60, 255, 255, 255)
            drawStar(canvas, px + 26f + i * 62f, y + 24f, 24f, starPaint)
        }
        y += 48f + 36f
    }

    val bodyPaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 36f
        isAntiAlias = true
    }
    val progressLayout = staticLayout(
        shareProgressText(context, item), bodyPaint, panelWidth, 2
    )
    canvas.save()
    canvas.translate(px, y)
    progressLayout.draw(canvas)
    canvas.restore()
    y += progressLayout.height + 20f
    val barBg = Paint().apply { color = Color.argb(52, 255, 255, 255); isAntiAlias = true }
    val barRect = RectF(px, y, width - 56f, y + 14f)
    canvas.drawRoundRect(barRect, 7f, 7f, barBg)
    if (item.fraction > 0f) {
        val fillWidth = (barRect.width() * item.fraction.coerceIn(0f, 1f)).coerceAtLeast(14f)
        val fillRect = RectF(barRect.left, barRect.top, barRect.left + fillWidth, barRect.bottom)
        canvas.drawRoundRect(fillRect, 7f, 7f, Paint().apply { color = accent; isAntiAlias = true })
    }
    y += 14f + 48f

    if (item.shareComment.isNotBlank()) {
        val commentPaint = TextPaint().apply {
            color = Color.rgb(232, 229, 245)
            textSize = 38f
            isAntiAlias = true
        }
        val commentLayout = staticLayout(
            "“${item.shareComment.take(52)}”", commentPaint, panelWidth, 3
        )
        canvas.save()
        canvas.translate(px, y)
        commentLayout.draw(canvas)
        canvas.restore()
    }

    val mark = BitmapFactory.decodeResource(context.resources, R.drawable.ic_seriee_mark)
    if (mark != null) {
        val scaledMark = Bitmap.createScaledBitmap(mark, 52, 52, true)
        canvas.drawBitmap(
            scaledMark, px, height - 130f,
            Paint().apply { isFilterBitmap = true; isAntiAlias = true }
        )
    }
    val namePaint = TextPaint().apply {
        color = Color.WHITE
        textSize = 38f
        isFakeBoldText = true
        isAntiAlias = true
    }
    canvas.drawText("Seriee", px + 68f, height - 92f, namePaint)

    return bitmap
}

/**
 * Black or white chip text on a poster-accent fill, chosen by computed WCAG
 * contrast rather than a perceived-luminance threshold (which put white text
 * on bright accents at ~2:1).
 */
private fun shareChipTextColor(accent: Int): Int {
    fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val srgb = value / 255.0
            return if (srgb <= 0.04045) srgb / 12.92 else Math.pow((srgb + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(Color.red(color)) +
            0.7152 * channel(Color.green(color)) +
            0.0722 * channel(Color.blue(color))
    }
    val accentLuminance = luminance(accent)
    val blackRatio = (accentLuminance + 0.05) / 0.05
    val whiteRatio = 1.05 / (accentLuminance + 0.05)
    return if (blackRatio >= whiteRatio) Color.BLACK else Color.WHITE
}
