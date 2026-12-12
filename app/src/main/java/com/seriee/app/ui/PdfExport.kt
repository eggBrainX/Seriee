package com.seriee.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.MediaItem
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Vetro P3d: export the whole collection as a simple printable PDF list —
 * one line per title with its status, progress and rating. Written either to
 * a user-picked document ([writeCollectionPdf]) or to the cache for sharing
 * ([shareCollectionPdf]).
 */
private const val PAGE_WIDTH = 595 // A4 at 72 dpi
private const val PAGE_HEIGHT = 842
private const val MARGIN = 40f
private const val LINE_HEIGHT = 22f

private fun buildCollectionPdf(context: Context, items: List<MediaItem>): PdfDocument {
    val document = PdfDocument()
    val titlePaint = Paint().apply {
        textSize = 20f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        isAntiAlias = true
    }
    val bodyPaint = Paint().apply {
        textSize = 11.5f
        isAntiAlias = true
    }
    val mutedPaint = Paint().apply {
        textSize = 10f
        color = android.graphics.Color.rgb(110, 110, 110)
        isAntiAlias = true
    }

    val sorted = items.sortedWith(
        compareBy<MediaItem> { it.status.ordinal }.thenBy { it.title.lowercase() }
    )
    var pageNumber = 1
    var page = document.startPage(
        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
    )
    var canvas = page.canvas
    var y = MARGIN + 10f

    fun newPage() {
        document.finishPage(page)
        pageNumber++
        page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        canvas = page.canvas
        y = MARGIN
    }

    canvas.drawText(context.getString(R.string.pdf_title), MARGIN, y, titlePaint)
    y += LINE_HEIGHT
    canvas.drawText(context.getString(R.string.pdf_item_count, items.size), MARGIN, y, mutedPaint)
    y += LINE_HEIGHT + 6f

    sorted.forEach { item ->
        if (y > PAGE_HEIGHT - MARGIN) newPage()
        val progress = if (item.type == com.seriee.app.data.MediaType.Movie) {
            context.getString(
                if (item.watchedEpisodes > 0) R.string.pdf_watched else R.string.pdf_not_watched
            )
        } else {
            context.getString(R.string.pdf_series_progress, item.watchedEpisodes, item.totalEpisodes, item.percent)
        }
        val rating = if (item.rating > 0) context.getString(R.string.pdf_rating, item.rating)
            else context.getString(R.string.pdf_rating_none)
        val line = "${item.title} — ${item.status.name} • $progress • $rating"
        // Truncate defensively so a long title never runs off the page.
        val maxChars = 95
        canvas.drawText(line.take(maxChars), MARGIN, y, bodyPaint)
        y += LINE_HEIGHT
    }

    document.finishPage(page)
    return document
}

/**
 * Writes the collection PDF into [uri] (e.g. from a CreateDocument picker) on
 * IO, so rendering and slow SAF providers never block the main thread
 * (issue #194). The document is built, written and closed on that one thread.
 */
suspend fun writeCollectionPdf(context: Context, uri: Uri, items: List<MediaItem>): Result<Int> =
    withContext(Dispatchers.IO) {
        runCatching {
            val document = buildCollectionPdf(context, items)
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    document.writeTo(out)
                } ?: error(context.getString(R.string.error_open_output))
            } finally {
                document.close()
            }
            items.size
        }.onFailure { if (it is CancellationException) throw it }
    }

/** Renders the collection PDF into the cache on IO, then opens the share sheet. */
suspend fun shareCollectionPdf(context: Context, items: List<MediaItem>): Result<Unit> =
    runCatching {
    val file = withContext(Dispatchers.IO) {
        val document = buildCollectionPdf(context, items)
        try {
            val target = ShareFiles.uniqueFile(
                File(context.cacheDir, "shared"), "seriee-collection", "pdf"
            )
            FileOutputStream(target).use { out -> document.writeTo(out) }
            target
        } finally {
            document.close()
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.pdf_share_text))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_pdf_button)))
    }
    }.onFailure { if (it is CancellationException) throw it }
