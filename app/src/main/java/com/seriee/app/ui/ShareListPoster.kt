package com.seriee.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.LIST_POSTER_MAX
import com.seriee.app.data.ListExportSource
import com.seriee.app.data.MediaItem
import com.seriee.app.data.PosterStore
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.buildListExportText
import com.seriee.app.data.listExportItems
import com.seriee.app.data.listExportListNames
import com.seriee.app.data.listExportTagNames
import com.seriee.app.data.listPosterColumns
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Round-3 #16: export any custom list / status / tag as a poster-grid
 * image (or plain text), coloured from the active theme palette.
 */
@Composable
fun ListPosterExportDialog(items: List<MediaItem>, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val listNames = remember(items) { listExportListNames(items) }
    val tagNames = remember(items) { listExportTagNames(items) }
    // 0 = custom list, 1 = status, 2 = tag. Default to whichever exists.
    var kind by rememberSaveable { mutableStateOf(if (listNames.isNotEmpty()) 0 else 1) }
    var listName by rememberSaveable { mutableStateOf(listNames.firstOrNull() ?: "") }
    var tagName by rememberSaveable { mutableStateOf(tagNames.firstOrNull() ?: "") }
    var statusName by rememberSaveable { mutableStateOf(WatchStatus.Watching.name) }
    var busy by remember { mutableStateOf(false) }

    val status = WatchStatus.entries.firstOrNull { it.name == statusName } ?: WatchStatus.Watching
    val source: ListExportSource? = when (kind) {
        0 -> listName.takeIf { it.isNotBlank() }?.let { ListExportSource.CustomList(it) }
        2 -> tagName.takeIf { it.isNotBlank() }?.let { ListExportSource.Tag(it) }
        else -> ListExportSource.Status(status)
    }
    val selected = remember(items, source) {
        source?.let { listExportItems(items, it) } ?: emptyList()
    }
    val heading = when (val s = source) {
        is ListExportSource.CustomList -> s.name
        is ListExportSource.Tag -> s.name
        is ListExportSource.Status -> stringResource(s.status.labelRes)
        null -> ""
    }
    val countText = stringResource(R.string.list_export_count, selected.size)
    val footer = stringResource(R.string.list_export_footer)
    val shareFailed = stringResource(R.string.list_export_share_failed)
    val chooserTitle = stringResource(R.string.list_export_title)

    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = p.popupContainerColor(),
        title = { Text(chooserTitle, color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(stringResource(R.string.list_export_source_list), kind == 0, onClick = { kind = 0 })
                    FilterChip(stringResource(R.string.list_export_source_status), kind == 1, onClick = { kind = 1 })
                    FilterChip(stringResource(R.string.list_export_source_tag), kind == 2, onClick = { kind = 2 })
                }
                Spacer(Modifier.height(12.dp))
                when (kind) {
                    0 -> if (listNames.isEmpty()) {
                        Text(stringResource(R.string.list_export_no_lists), color = p.muted)
                    } else {
                        DropdownField(
                            label = stringResource(R.string.list_export_source_list),
                            valueLabel = listName,
                            options = listNames.map { it to it },
                            onSelect = { listName = it },
                            selectedValue = listName,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    2 -> if (tagNames.isEmpty()) {
                        Text(stringResource(R.string.list_export_no_tags), color = p.muted)
                    } else {
                        DropdownField(
                            label = stringResource(R.string.list_export_source_tag),
                            valueLabel = tagName,
                            options = tagNames.map { it to it },
                            onSelect = { tagName = it },
                            selectedValue = tagName,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> DropdownField(
                        label = stringResource(R.string.list_export_source_status),
                        valueLabel = stringResource(status.labelRes),
                        options = WatchStatus.entries.map { it.name to stringResource(it.labelRes) },
                        onSelect = { statusName = it },
                        selectedValue = statusName,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (selected.isEmpty()) {
                        stringResource(R.string.list_export_empty)
                    } else {
                        countText + if (selected.size > LIST_POSTER_MAX) {
                            " " + stringResource(R.string.list_export_capped, LIST_POSTER_MAX)
                        } else {
                            ""
                        }
                    },
                    color = p.muted,
                    fontSize = 14.sp
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    enabled = selected.isNotEmpty() && !busy,
                    onClick = {
                        val text = buildListExportText(
                            heading = "$heading (${selected.size})",
                            items = selected,
                            footer = footer,
                            truncatedNote = { omitted ->
                                resources.getString(
                                    R.string.list_export_text_truncated, omitted
                                )
                            }
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        // Hunt4 H: a huge EXTRA_TEXT (now capped) or a
                        // missing receiver must toast, not crash.
                        runCatching {
                            context.startActivity(com.seriee.app.shareChooser(intent, chooserTitle))
                        }.onSuccess { onDismiss() }
                            .onFailure {
                                Toast.makeText(context, shareFailed, Toast.LENGTH_LONG).show()
                            }
                    }
                ) { Text(stringResource(R.string.list_export_share_text)) }
                TextButton(
                    enabled = selected.isNotEmpty() && !busy,
                    onClick = {
                        busy = true
                        val grid = selected.take(LIST_POSTER_MAX)
                        val title = heading
                        val total = selected.size
                        scope.launch {
                            try {
                                shareListPosterImage(context, title, total, grid, p, footer, chooserTitle)
                                onDismiss()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context, R.string.list_export_image_failed, Toast.LENGTH_LONG,
                                ).show()
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(stringResource(R.string.list_export_share_image)) }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private suspend fun shareListPosterImage(
    context: Context,
    heading: String,
    total: Int,
    items: List<MediaItem>,
    palette: SeriePalette,
    footer: String,
    chooserTitle: String
) {
    val file = withContext(Dispatchers.IO) {
        renderListPosterFile(context, heading, total, items, palette, footer)
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "$heading ($total)\n$footer")
        clipData = ClipData.newUri(context.contentResolver, heading, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(com.seriee.app.shareChooser(intent, chooserTitle))
    }
}

private suspend fun renderListPosterFile(
    context: Context,
    heading: String,
    total: Int,
    items: List<MediaItem>,
    palette: SeriePalette,
    footer: String
): File {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(palette.bg.toArgb())

    val titlePaint = Paint().apply {
        color = palette.text.toArgb()
        textSize = 72f
        isFakeBoldText = true
        isAntiAlias = true
    }
    val mutedPaint = Paint().apply {
        color = palette.muted.toArgb()
        textSize = 40f
        isAntiAlias = true
    }
    canvas.drawText(ellipsize(heading, titlePaint, width - 144f), 72f, 140f, titlePaint)
    canvas.drawText("$total", 72f, 205f, mutedPaint)

    val columns = listPosterColumns(items.size)
    val rows = (items.size + columns - 1) / columns
    val gridTop = 250f
    val gridBottom = height - 110f
    val gap = 18f
    val cellW = (width - 144f - gap * (columns - 1)) / columns
    val cellH = (gridBottom - gridTop - gap * (rows - 1)) / rows
    val placeholder = Paint().apply { color = palette.card.toArgb(); isAntiAlias = true }
    val initialPaint = Paint().apply {
        color = palette.muted.toArgb()
        textSize = 64f
        isFakeBoldText = true
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }
    items.forEachIndexed { index, item ->
        val col = index % columns
        val row = index / columns
        val left = 72f + col * (cellW + gap)
        val top = gridTop + row * (cellH + gap)
        val dest = RectF(left, top, left + cellW, top + cellH)
        canvas.drawRoundRect(dest, 24f, 24f, placeholder)
        val (poster, recyclePoster) = loadListPosterBitmap(context, item.poster)
        if (poster != null) {
            // Centre-crop the poster into the cell.
            val scale = maxOf(cellW / poster.width, cellH / poster.height)
            val srcW = (cellW / scale).toInt().coerceAtMost(poster.width)
            val srcH = (cellH / scale).toInt().coerceAtMost(poster.height)
            val srcLeft = (poster.width - srcW) / 2
            val srcTop = (poster.height - srcH) / 2
            canvas.save()
            canvas.clipRect(dest)
            canvas.drawBitmap(
                poster,
                Rect(srcLeft, srcTop, srcLeft + srcW, srcTop + srcH),
                dest,
                Paint().apply { isAntiAlias = true; isFilterBitmap = true }
            )
            canvas.restore()
        } else {
            val initial = item.title.trim().firstOrNull()?.uppercase() ?: "?"
            canvas.drawText(
                initial,
                left + cellW / 2f,
                top + cellH / 2f + 22f,
                initialPaint
            )
        }
        // File-decoded bitmaps are caller-owned (Coil-cached ones are not):
        // free each before the next decode so peak memory stays at one poster.
        if (recyclePoster) poster?.recycle()
    }
    canvas.drawText(ellipsize(footer, mutedPaint, width - 144f), 72f, height - 48f, mutedPaint)

    val file = ShareFiles.uniqueFile(File(context.cacheDir, "shared"), "seriee-list", "png")
    try {
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    } finally {
        bitmap.recycle()
    }
    return file
}

private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.take(end) + "…") > maxWidth) end--
    return text.take(end) + "…"
}

/**
 * Same guarded poster source as the per-title share card (#334/#355).
 * Returns the bitmap plus whether the caller owns it (file decodes are
 * caller-owned and must be recycled; Coil-cached ones must not be).
 * Local files are sampled down to the cell size class first: legacy /
 * restored posters can be multi-megapixel and a full decode would dwarf
 * the 360x540 Coil path.
 */
private suspend fun loadListPosterBitmap(context: Context, poster: String): Pair<Bitmap?, Boolean> {
    val source = sharePosterSource(
        poster,
        if (PosterStore.isLocalPath(poster)) PosterStore.fileFor(context, poster) else null
    ) ?: return null to false
    if (source is File) {
        val fromFile = runCatching { decodeSampledFile(source) }.getOrNull()
        if (fromFile != null) return fromFile to true
    }
    val fromCoil = runCatching {
        val request = ImageRequest.Builder(context)
            .data(source)
            .allowHardware(false)
            .size(360, 540)
            .build()
        (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()
    return fromCoil to false
}

/** Bounds-first sampled decode sized for a 360x540 cell (2x headroom). */
private fun decodeSampledFile(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 360 && bounds.outHeight / (sample * 2) >= 270) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}
