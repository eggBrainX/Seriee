package com.seriee.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * CSV export of the collection (issue #118): one row per title in a flat,
 * spreadsheet-friendly table, sitting beside the PDF export. The text
 * builder ([buildCollectionCsv]) is pure so it is unit-tested directly;
 * writing/sharing mirrors [PdfExport].
 *
 * Columns: Title, Type, Status, Seasons, Episodes Watched, Episodes Total,
 * Progress %, Rating, Release Year, Tags. Type/Status use the enum names —
 * stable across locales, which is what a spreadsheet or another tracker
 * wants. Rows are ordered like the PDF export (status, then title).
 */
val COLLECTION_CSV_HEADER: List<String> = listOf(
    "Title",
    "Type",
    "Status",
    "Seasons",
    "Episodes Watched",
    "Episodes Total",
    "Progress %",
    "Rating",
    "Release Year",
    "Tags"
)

private const val CSV_BOM = "\uFEFF"

/**
 * Spreadsheet formula-injection guard: a cell whose first meaningful
 * character is one of `= + - @ | %` would be evaluated as a formula (or a
 * DDE command, for `|`) by Excel / Sheets, so it is prefixed with a single
 * quote (the same discipline as the KasirKu2 CSV fix). The quote renders as
 * part of the value in raw text but forces spreadsheet apps to treat the
 * cell as text.
 *
 * "Meaningful" skips broadly: spreadsheet apps trim more than space/tab
 * before evaluating, so any whitespace (including NBSP and other Unicode
 * spaces), ISO control characters (CR, LF, VT, FF, …) and a leading BOM are
 * all skipped when looking for the trigger character (issue #196).
 */
internal fun guardCsvFormula(value: String): String {
    val first = value.dropWhile {
        it.isWhitespace() || it.isISOControl() || it == '\uFEFF'
    }.firstOrNull() ?: return value
    return if (first in "=+-@|%") "'$value" else value
}

/** RFC 4180 escaping: quote when the field contains a comma, quote, CR or LF; double internal quotes. */
fun escapeCsvField(raw: String): String {
    val guarded = guardCsvFormula(raw)
    return if (guarded.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
        "\"" + guarded.replace("\"", "\"\"") + "\""
    } else {
        guarded
    }
}

/**
 * Release year in the device's local zone, matching how the UI formats the
 * date (issue #196), bounded like every other parsed timestamp so a crafted
 * value degrades to a blank year instead of an absurd one (issue #195).
 * Missing or non-positive timestamps export blank, never 1970.
 */
private fun releaseYear(item: MediaItem, zone: ZoneId): String =
    // A crafted/corrupt releaseDate degrades to a blank year instead of
    // exporting an absurd one (issue #195), and the year is read in the
    // device's local zone like the UI (issue #196); non-positive dates
    // export blank, never 1970.
    item.releaseDate?.takeIf { it > 0 }?.let {
        runCatching {
            Instant.ofEpochMilli(it).atZone(zone).year
                .takeIf { year -> year in 1..9999 }?.toString() ?: ""
        }.getOrDefault("")
    } ?: ""

private fun csvRow(item: MediaItem, zone: ZoneId): List<String> = listOf(
    item.title,
    item.type.name,
    item.status.name,
    if (item.type == MediaType.Movie) "" else item.effectiveSeasons.size.toString(),
    item.watchedEpisodes.toString(),
    item.totalEpisodes.toString(),
    item.percent.toString(),
    if (item.rating > 0) item.rating.toString() else "",
    releaseYear(item, zone),
    item.tags.joinToString("; ")
)

/**
 * Builds the full CSV document (header + one row per title), CRLF line
 * endings. [zone] decides the Release Year column and defaults to the
 * device zone; tests pin it explicitly.
 */
fun buildCollectionCsv(
    items: List<MediaItem>,
    zone: ZoneId = ZoneId.systemDefault()
): String {
    val sorted = items.sortedWith(
        compareBy<MediaItem> { it.status.ordinal }
            // Locale-independent order (issue #372): device-locale
            // lowercasing (e.g. Turkish dotted I) reordered exports.
            .thenBy { it.title.lowercase(Locale.ROOT) }
    )
    val sb = StringBuilder()
    sb.append(COLLECTION_CSV_HEADER.joinToString(",") { escapeCsvField(it) }).append("\r\n")
    sorted.forEach { item ->
        sb.append(csvRow(item, zone).joinToString(",") { escapeCsvField(it) }).append("\r\n")
    }
    return sb.toString()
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
 * Writes the collection CSV into [uri] (e.g. from a CreateDocument
 * picker). A UTF-8 BOM is prepended so Excel detects the encoding.
 * Building the document and writing it run on [Dispatchers.IO] so a very
 * large collection or a slow SAF provider never janks or ANRs the main
 * thread (issues #194, #196).
 */
suspend fun writeCollectionCsv(
    context: Context,
    uri: Uri,
    items: List<MediaItem>,
    onWriting: () -> Unit = {}
): Result<Int> =
    withContext(Dispatchers.IO) {
        var writingStarted = false
        try {
            val result = runCatching {
                val bytes = (CSV_BOM + buildCollectionCsv(items)).toByteArray(Charsets.UTF_8)
                // A cancel during the build must not enter Write.
                currentCoroutineContext().ensureActive()
                // Commit point (hunt7 B), as in the PDF export: a
                // cancel accepted before Write aborts before the
                // picked document is opened; after it, the write
                // completes and is reported as success.
                onWriting()
                writingStarted = true
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: error(context.getString(R.string.error_open_output))
                items.size
            }.onFailure { if (it is CancellationException) throw it }
            if (result.isFailure && !writingStarted) {
                deleteEmptyExportDocument(context, uri)
            }
            result
        } catch (error: Throwable) {
            if (!writingStarted) deleteEmptyExportDocument(context, uri)
            throw error
        }
    }

/**
 * Renders the collection CSV into the cache (on [Dispatchers.IO]) and
 * opens the share sheet back on the caller's dispatcher.
 */
suspend fun shareCollectionCsv(
    context: Context,
    items: List<MediaItem>,
    onWriting: () -> Unit = {}
): Result<Unit> =
    runCatching {
        val file = withContext(Dispatchers.IO) {
            // Build before the commit point (hunt8 C17, like PDF
            // share): entering Write first refused cancel during
            // the build for no reason.
            val bytes = (CSV_BOM + buildCollectionCsv(items)).toByteArray(Charsets.UTF_8)
            currentCoroutineContext().ensureActive()
            onWriting()
            val target = ShareFiles.uniqueFile(
                File(context.cacheDir, "shared"), "seriee-collection", "csv"
            )
            FileOutputStream(target).use { out -> out.write(bytes) }
            target
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.csv_share_text))
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_csv_button)))
    }.onFailure { if (it is CancellationException) throw it }
