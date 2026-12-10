package com.seriee.app.ui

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
import java.time.ZoneOffset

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
 * Spreadsheet formula-injection guard: a cell whose first non-blank
 * character is one of `= + - @` would be evaluated as a formula by Excel /
 * Sheets, so it is prefixed with a single quote (the same discipline as the
 * KasirKu2 CSV fix). The quote renders as part of the value in raw text but
 * forces spreadsheet apps to treat the cell as text.
 */
internal fun guardCsvFormula(value: String): String {
    val first = value.dropWhile { it == ' ' || it == '\t' }.firstOrNull() ?: return value
    return if (first == '=' || first == '+' || first == '-' || first == '@') "'$value" else value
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

private fun releaseYear(item: MediaItem): String =
    // A crafted/corrupt releaseDate degrades to a blank year instead of
    // exporting an absurd one (Long.MAX_VALUE is year 292278994; it does
    // not throw, verified in CI) (issue #195).
    item.releaseDate?.let {
        runCatching {
            Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).year
                .takeIf { year -> year in 1..9999 }?.toString() ?: ""
        }.getOrDefault("")
    } ?: ""

private fun csvRow(item: MediaItem): List<String> = listOf(
    item.title,
    item.type.name,
    item.status.name,
    if (item.type == MediaType.Movie) "" else item.effectiveSeasons.size.toString(),
    item.watchedEpisodes.toString(),
    item.totalEpisodes.toString(),
    item.percent.toString(),
    if (item.rating > 0) item.rating.toString() else "",
    releaseYear(item),
    item.tags.joinToString("; ")
)

/** Builds the full CSV document (header + one row per title), CRLF line endings. */
fun buildCollectionCsv(items: List<MediaItem>): String {
    val sorted = items.sortedWith(
        compareBy<MediaItem> { it.status.ordinal }.thenBy { it.title.lowercase() }
    )
    val sb = StringBuilder()
    sb.append(COLLECTION_CSV_HEADER.joinToString(",") { escapeCsvField(it) }).append("\r\n")
    sorted.forEach { item ->
        sb.append(csvRow(item).joinToString(",") { escapeCsvField(it) }).append("\r\n")
    }
    return sb.toString()
}

/** Writes the collection CSV into [uri] (e.g. from a CreateDocument picker). A UTF-8 BOM is prepended so Excel detects the encoding. */
fun writeCollectionCsv(context: Context, uri: Uri, items: List<MediaItem>): Result<Int> =
    runCatching {
        val bytes = (CSV_BOM + buildCollectionCsv(items)).toByteArray(Charsets.UTF_8)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
        } ?: error(context.getString(R.string.error_open_output))
        items.size
    }

/**
 * Renders the collection CSV into the cache and opens the share sheet.
 * Guarded like the export path (issue #195): a write failure or a missing
 * share target shows the failure toast instead of crashing.
 */
fun shareCollectionCsv(context: Context, items: List<MediaItem>) {
    runCatching {
        val file = ShareFiles.uniqueFile(
            File(context.cacheDir, "shared"), "seriee-collection", "csv"
        )
        FileOutputStream(file).use { out ->
            out.write((CSV_BOM + buildCollectionCsv(items)).toByteArray(Charsets.UTF_8))
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.csv_share_text))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_csv_button)))
    }.onFailure { error ->
        Toast.makeText(
            context,
            context.getString(R.string.csv_export_failed, error.localizedMessage ?: ""),
            Toast.LENGTH_LONG
        ).show()
    }
}
