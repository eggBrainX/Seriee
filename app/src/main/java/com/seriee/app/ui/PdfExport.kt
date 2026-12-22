package com.seriee.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.PdfCatalogElement
import com.seriee.app.data.PdfCatalogScope
import com.seriee.app.data.PdfExportProgress
import com.seriee.app.data.PosterStore
import com.seriee.app.data.pdfCatalogItems
import com.seriee.app.data.pdfCatalogSections
import com.seriee.app.data.planPdfCatalogPages
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * PDF collection catalog (issue #454): a clean multi-page, print-friendly
 * catalog of the whole library, one status, or one custom list. Each row
 * carries a poster thumbnail, title, type/year/tags, localized status,
 * star rating and episode progress with a progress bar, grouped under
 * status section bands with a page footer.
 *
 * The layout is deliberately light (white page, dark text) whatever the
 * app theme is, so it prints and archives well. Scoping, grouping and
 * pagination are pure logic in `data/PdfCatalog.kt`; this file only draws
 * the planned pages. Written either to a user-picked document
 * ([writeCollectionPdf]) or to the cache for sharing ([shareCollectionPdf]).
 */
/** Hard catalog cap: PdfDocument retains all pages until writeTo(). */
private const val MAX_PDF_TITLES = 2_000

/** Poster loads per page run with this bounded parallelism. */
private const val PDF_THUMB_PARALLELISM = 4

private const val PAGE_WIDTH = 595 // A4 at 72 dpi
private const val PAGE_HEIGHT = 842
private const val MARGIN = 40f
private const val CONTENT_RIGHT = PAGE_WIDTH - MARGIN
private const val COVER_HEIGHT = 66
private const val HEADER_COST = 28
private const val ROW_COST = 64
private const val POSTER_WIDTH = 38f
private const val POSTER_HEIGHT = 57f
private const val TEXT_X = MARGIN + POSTER_WIDTH + 10f
private const val SIDE_X = 428f
private const val SIDE_WIDTH = CONTENT_RIGHT - SIDE_X
private const val FOOTER_Y = PAGE_HEIGHT - 24f
private const val CONTENT_BOTTOM = PAGE_HEIGHT - 40

private val INK = Color.rgb(26, 26, 30)
private val MUTED = Color.rgb(102, 106, 114)
private val BAND = Color.rgb(238, 240, 244)
private val ACCENT = Color.rgb(59, 91, 219)
private val TRACK = Color.rgb(227, 230, 235)
private val TILE = Color.rgb(232, 234, 238)

private fun paint(size: Float, color: Int = INK, bold: Boolean = false) = TextPaint().apply {
    textSize = size
    this.color = color
    isAntiAlias = true
    if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
}

/** Human-readable name of [scope] for the cover header. */
private fun scopeName(context: Context, scope: PdfCatalogScope): String = when (scope) {
    PdfCatalogScope.All -> context.getString(R.string.pdf_scope_all)
    is PdfCatalogScope.Status -> context.getString(scope.status.labelRes)
    is PdfCatalogScope.CustomList -> scope.name
}

/**
 * Best-effort small poster decode through the same guarded
 * [sharePosterSource] trust rules as share cards (issue #347): local
 * posters resolve via [PosterStore], remote ones load through Coil, and
 * raw absolute/content values are never handed to a decoder. Decoded at
 * thumbnail size so a large catalog stays light; null draws an initials
 * tile instead. Coil may return a cached bitmap, so callers must not
 * recycle the result.
 */
private suspend fun loadPosterThumb(context: Context, item: MediaItem): Bitmap? {
    val source = sharePosterSource(
        item.poster,
        if (PosterStore.isLocalPath(item.poster)) {
            PosterStore.fileFor(context, item.poster)
        } else {
            null
        }
    ) ?: return null
    return try {
        val request = ImageRequest.Builder(context)
            .data(source)
            .size(114, 171)
            .allowHardware(false)
            .build()
        (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    } catch (e: CancellationException) {
        // Dismissing the dialog must stop the export, not draw fallbacks
        // for every remaining page.
        throw e
    } catch (e: Exception) {
        null
    }
}

private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String =
    TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()

private fun releaseYear(item: MediaItem): String =
    item.releaseDate?.takeIf { it > 0 }?.let {
        runCatching {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).year
                .takeIf { year -> year in 1..9999 }?.toString() ?: ""
        }.getOrDefault("")
    } ?: ""

private fun drawCover(
    context: Context,
    canvas: Canvas,
    scope: PdfCatalogScope,
    itemCount: Int
) {
    var y = MARGIN + 16f
    canvas.drawText(context.getString(R.string.pdf_title), MARGIN, y, paint(20f, bold = true))
    y += 20f
    val generated = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date())
    val subtitle = listOf(
        scopeName(context, scope),
        context.getString(R.string.pdf_item_count, itemCount),
        context.getString(R.string.pdf_generated_on, generated)
    ).joinToString("  •  ")
    val subtitlePaint = paint(10.5f, MUTED)
    canvas.drawText(
        ellipsize(subtitle, subtitlePaint, CONTENT_RIGHT - MARGIN), MARGIN, y, subtitlePaint
    )
    y += 12f
    canvas.drawRect(MARGIN, y, CONTENT_RIGHT, y + 1.5f, Paint().apply { color = ACCENT })
}

private fun drawSectionHeader(
    context: Context,
    canvas: Canvas,
    header: PdfCatalogElement.SectionHeader,
    top: Float
) {
    val band = RectF(MARGIN, top + 4f, CONTENT_RIGHT, top + HEADER_COST - 4f)
    canvas.drawRoundRect(band, 5f, 5f, Paint().apply { color = BAND; isAntiAlias = true })
    val label = buildString {
        append(context.getString(header.status.labelRes))
        if (header.continued) append(" ").append(context.getString(R.string.pdf_continued))
    }
    val baseline = top + HEADER_COST / 2f + 4f
    canvas.drawText(label, MARGIN + 10f, baseline, paint(11f, bold = true))
    val count = context.getString(R.string.pdf_item_count, header.itemCount)
    val countPaint = paint(10f, MUTED)
    canvas.drawText(count, CONTENT_RIGHT - 10f - countPaint.measureText(count), baseline, countPaint)
}

private fun drawRow(
    context: Context,
    canvas: Canvas,
    item: MediaItem,
    poster: Bitmap?,
    top: Float
) {
    val posterRect = RectF(MARGIN, top + 3f, MARGIN + POSTER_WIDTH, top + 3f + POSTER_HEIGHT)
    if (poster != null) {
        // Centre-crop the thumbnail into the poster frame.
        val scale = maxOf(
            POSTER_WIDTH / poster.width.coerceAtLeast(1),
            POSTER_HEIGHT / poster.height.coerceAtLeast(1)
        )
        val drawnWidth = poster.width * scale
        val drawnHeight = poster.height * scale
        canvas.save()
        canvas.clipRect(posterRect)
        canvas.drawBitmap(
            poster,
            null,
            RectF(
                posterRect.left + (POSTER_WIDTH - drawnWidth) / 2f,
                posterRect.top + (POSTER_HEIGHT - drawnHeight) / 2f,
                posterRect.left + (POSTER_WIDTH + drawnWidth) / 2f,
                posterRect.top + (POSTER_HEIGHT + drawnHeight) / 2f
            ),
            Paint().apply { isFilterBitmap = true; isAntiAlias = true }
        )
        canvas.restore()
    } else {
        canvas.drawRoundRect(posterRect, 4f, 4f, Paint().apply { color = TILE; isAntiAlias = true })
        val initials = item.title.trim().split(Regex("\\s+"))
            .take(2).mapNotNull { it.firstOrNull()?.uppercase() }.joinToString("")
        val initialsPaint = paint(13f, MUTED, bold = true)
        canvas.drawText(
            initials,
            posterRect.centerX() - initialsPaint.measureText(initials) / 2f,
            posterRect.centerY() + 4.5f,
            initialsPaint
        )
    }

    val textWidth = SIDE_X - TEXT_X - 12f
    val titlePaint = paint(12.5f, bold = true)
    canvas.drawText(ellipsize(item.title, titlePaint, textWidth), TEXT_X, top + 20f, titlePaint)
    val meta = listOf(
        context.getString(item.type.labelRes),
        releaseYear(item),
        if (item.type == MediaType.Movie) "" else {
            context.resources.getQuantityString(
                R.plurals.pdf_seasons, item.effectiveSeasons.size, item.effectiveSeasons.size
            )
        }
    ).filter { it.isNotBlank() }.joinToString("  •  ")
    val metaPaint = paint(10f, MUTED)
    canvas.drawText(ellipsize(meta, metaPaint, textWidth), TEXT_X, top + 37f, metaPaint)
    if (item.tags.isNotEmpty()) {
        canvas.drawText(
            ellipsize(item.tags.joinToString(", "), metaPaint, textWidth),
            TEXT_X, top + 52f, metaPaint
        )
    }

    val statusPaint = paint(10.5f, bold = true)
    val status = ellipsize(context.getString(item.status.labelRes), statusPaint, SIDE_WIDTH)
    canvas.drawText(status, CONTENT_RIGHT - statusPaint.measureText(status), top + 20f, statusPaint)
    val rating = if (item.rating > 0) {
        context.getString(R.string.pdf_rating, item.rating)
    } else {
        context.getString(R.string.pdf_rating_none)
    }
    val progress = if (item.type == MediaType.Movie) {
        context.getString(
            if (item.watchedEpisodes > 0) R.string.pdf_watched else R.string.pdf_not_watched
        )
    } else {
        context.getString(
            R.string.pdf_series_progress, item.watchedEpisodes, item.totalEpisodes, item.percent
        )
    }
    val sidePaint = paint(10f, MUTED)
    val sideLine = ellipsize("$rating  •  $progress", sidePaint, SIDE_WIDTH)
    canvas.drawText(sideLine, CONTENT_RIGHT - sidePaint.measureText(sideLine), top + 37f, sidePaint)
    // Progress bar, right-aligned under the status block.
    val barTop = top + 46f
    val bar = RectF(CONTENT_RIGHT - SIDE_WIDTH, barTop, CONTENT_RIGHT, barTop + 5f)
    canvas.drawRoundRect(bar, 2.5f, 2.5f, Paint().apply { color = TRACK; isAntiAlias = true })
    if (item.fraction > 0f) {
        val fill = RectF(bar.left, barTop, bar.left + SIDE_WIDTH * item.fraction, barTop + 5f)
        canvas.drawRoundRect(fill, 2.5f, 2.5f, Paint().apply { color = ACCENT; isAntiAlias = true })
    }
}

private suspend fun buildCatalogPdf(
    context: Context,
    items: List<MediaItem>,
    scope: PdfCatalogScope,
    onProgress: (PdfExportProgress) -> Unit = {}
): PdfDocument {
    val scoped = pdfCatalogItems(items, scope)
    // PdfDocument retains every page's native content until writeTo():
    // memory grows with catalog size (posters embedded per page), so
    // refuse oversized exports explicitly instead of risking OOM.
    require(scoped.size <= MAX_PDF_TITLES) {
        context.getString(R.string.pdf_catalog_too_large, MAX_PDF_TITLES)
    }
    val pages = planPdfCatalogPages(
        sections = pdfCatalogSections(items, scope),
        firstPageCapacity = CONTENT_BOTTOM - MARGIN.toInt() - COVER_HEIGHT,
        pageCapacity = CONTENT_BOTTOM - MARGIN.toInt(),
        headerCost = HEADER_COST,
        rowCost = ROW_COST
    )
    // Page/title totals are known once planned, so progress is a real
    // percent from the first page (loading audit A14), not a spinner.
    onProgress(PdfExportProgress(0, pages.size, 0, scoped.size))
    var titlesDone = 0
    val document = PdfDocument()
    // Hunt4 H: the caller can only close the document on success, so a
    // cancellation/failure mid-build must close it here or the native
    // PdfDocument (and every finished page) leaks.
    try {
    pages.forEachIndexed { pageIndex, elements ->
        currentCoroutineContext().ensureActive()
        // Load this page's thumbnails only (bounded parallelism), so a
        // page of uncached posters does not serialize minutes of fetches.
        val thumbs = mutableMapOf<String, Bitmap?>()
        val pageRows = elements.filterIsInstance<PdfCatalogElement.Row>()
        coroutineScope {
            pageRows.chunked(PDF_THUMB_PARALLELISM).forEach { chunk ->
                chunk.map { row ->
                    async { row.item.id to loadPosterThumb(context, row.item) }
                }.awaitAll().forEach { (id, bitmap) -> thumbs[id] = bitmap }
            }
        }
        val page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
        )
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        var y = MARGIN
        if (pageIndex == 0) {
            drawCover(context, canvas, scope, scoped.size)
            y += COVER_HEIGHT
        }
        elements.forEach { element ->
            when (element) {
                is PdfCatalogElement.SectionHeader -> {
                    drawSectionHeader(context, canvas, element, y)
                    y += HEADER_COST
                }
                is PdfCatalogElement.Row -> {
                    drawRow(context, canvas, element.item, thumbs[element.item.id], y)
                    y += ROW_COST
                }
            }
        }
        val footer = context.getString(R.string.pdf_page_of, pageIndex + 1, pages.size)
        val footerPaint = paint(9.5f, MUTED)
        canvas.drawText(
            footer,
            (PAGE_WIDTH - footerPaint.measureText(footer)) / 2f,
            FOOTER_Y,
            footerPaint
        )
        document.finishPage(page)
        titlesDone += pageRows.size
        onProgress(
            PdfExportProgress(
                pagesDone = pageIndex + 1,
                pagesTotal = pages.size,
                titlesDone = titlesDone,
                titlesTotal = scoped.size
            )
        )
    }
    } catch (e: Throwable) {
        runCatching { document.close() }
        throw e
    }
    return document
}

/**
 * Writes the catalog PDF for [scope] into [uri] (e.g. from a CreateDocument
 * picker) on IO, so rendering, poster loads and slow SAF providers never
 * block the main thread (issue #194). Returns the exported title count.
 */
suspend fun writeCollectionPdf(
    context: Context,
    uri: Uri,
    items: List<MediaItem>,
    scope: PdfCatalogScope = PdfCatalogScope.All,
    onProgress: (PdfExportProgress) -> Unit = {},
    onWriting: () -> Unit = {}
): Result<Int> =
    withContext(Dispatchers.IO) {
        var writingStarted = false
        try {
            val result = runCatching {
                val document = buildCatalogPdf(context, items, scope, onProgress)
                // A cancel during rendering must not start writing a
                // partial catalog over the picked document.
                currentCoroutineContext().ensureActive()
                try {
                    // Commit point (hunt7 B): from here the write runs
                    // to completion and cancel is no longer offered,
                    // so a complete file is never reported cancelled.
                    // onWriting may throw CancellationException when a
                    // cancel was accepted first — before the picked
                    // document is opened.
                    onWriting()
                    writingStarted = true
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        document.writeTo(out)
                    } ?: error(context.getString(R.string.error_open_output))
                } finally {
                    document.close()
                }
                pdfCatalogItems(items, scope).size
            }.onFailure { if (it is CancellationException) throw it }
            if (result.isFailure && !writingStarted) {
                deleteEmptyExportDocument(context, uri)
            }
            result
        } catch (error: Throwable) {
            // The picker already created the destination document:
            // a render that never reached Write must not leave a
            // 0-byte file that looks like the export (hunt7 B) — but
            // only a provably empty document is removed (hunt8 C1).
            if (!writingStarted) deleteEmptyExportDocument(context, uri)
            throw error
        }
    }

/**
 * True only when an export destination is provably the empty
 * document the picker just created (hunt8 C1). A provider may return
 * a pre-existing document for the chosen name (overwrite-confirm /
 * document-reuse flows): deleting that on cancel/failure would
 * destroy the user's previous file, which they only agreed to
 * replace with a successful export. Unknown size is never deleted.
 */
internal fun shouldDeleteExportDocument(sizeBytes: Long?): Boolean =
    sizeBytes == 0L

/**
 * Best-effort removal of a picker-created document never written to:
 * only when it is still provably empty (see
 * [shouldDeleteExportDocument]).
 */
internal fun deleteEmptyExportDocument(context: Context, uri: Uri) {
    runCatching {
        val size = context.contentResolver.query(
            uri, arrayOf(OpenableColumns.SIZE), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) {
                cursor.getLong(0)
            } else {
                null
            }
        }
        if (shouldDeleteExportDocument(size)) {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }
    }
}

/** Renders the catalog PDF for [scope] into the cache on IO, then opens the share sheet. */
suspend fun shareCollectionPdf(
    context: Context,
    items: List<MediaItem>,
    scope: PdfCatalogScope = PdfCatalogScope.All,
    onProgress: (PdfExportProgress) -> Unit = {},
    onWriting: () -> Unit = {}
): Result<Unit> =
    runCatching {
        val file = withContext(Dispatchers.IO) {
            val document = buildCatalogPdf(context, items, scope, onProgress)
            currentCoroutineContext().ensureActive()
            onWriting()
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
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.share_pdf_button))
            )
        }
    }.onFailure { if (it is CancellationException) throw it }
