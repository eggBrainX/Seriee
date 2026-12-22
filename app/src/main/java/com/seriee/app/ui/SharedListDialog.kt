package com.seriee.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.ShareFiles
import com.seriee.app.data.MediaItem
import com.seriee.app.data.SharedList
import com.seriee.app.data.readBoundedBytes
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Scanned QR chunks (index -> base64 slice) as a string-keyed map. */
private val SharedListChunksSaver = mapSaver<Map<Int, String>>(
    save = { chunks -> chunks.mapKeys { it.key.toString() } },
    restore = { saved ->
        saved.entries.mapNotNull { (key, value) ->
            val index = key.toIntOrNull() ?: return@mapNotNull null
            val slice = value as? String ?: return@mapNotNull null
            index to slice
        }.toMap()
    },
)

/**
 * Shared watchlist (issue #441): export one custom list as QR code(s),
 * a shareable file, or a copyable code; import a friend's list by
 * scanning a QR image, pasting the code, or opening the file. Preview
 * first, then apply — existing titles just join the list, new ones are
 * added as Plan to Watch. No server, no account.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SharedListDialog(vm: SerieeViewModel, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Tab/selection/import state are saveable: plain remember lost a
    // multi-part QR import (scanned chunks, paste, preview) on rotation.
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 share, 1 import

    // Share state
    val listNames = remember(vm.items) { vm.customListNames() }
    var selectedList by rememberSaveable { mutableStateOf(listNames.firstOrNull()) }
    var chunkIndex by rememberSaveable { mutableIntStateOf(0) }
    // A restored/late list selection can be missing (lists loaded after
    // first composition, or the selected list was deleted): fall back to
    // the first list instead of stranding the share tab with no code.
    LaunchedEffect(listNames) {
        val current = selectedList
        if (listNames.isNotEmpty() && (current == null || current !in listNames)) {
            selectedList = listNames.first()
            chunkIndex = 0
        }
    }
    // Encode + QR bitmap run off the main thread (deflate/base64 of up to
    // 500 entries and a 720x720 bitmap used to run in remember during
    // composition, on every vm.items identity change). Holders are keyed
    // by exactly what they were computed for, so a stale code/QR for a
    // previous list or library state is never shown or shared while the
    // replacement is being computed.
    // Entries the encoded code actually carries after fitting to the import
    // cap; exported lists can be trimmed, which the dialog warns about.
    var fittedEntryCount by remember { mutableStateOf(0) }
    var encodedHolder by remember {
        mutableStateOf<Pair<Pair<String?, List<MediaItem>>, Pair<List<String>, Int>>?>(null)
    }
    LaunchedEffect(selectedList, vm.items) {
        val list = selectedList
        val items = vm.items
        val encoded = withContext(Dispatchers.Default) {
            if (list == null) {
                Triple(emptyList<String>(), 0, 0)
            } else {
                val payload = SharedList.payloadFor(list, items)
                Triple(
                    SharedList.encode(payload),
                    // Source-list size, not the capped payload size:
                    // comparing fitted against the capped count hid
                    // the over-500 truncation entirely (issue #555).
                    payload.totalCount,
                    SharedList.fittedPayload(payload).entries.size
                )
            }
        }
        fittedEntryCount = encoded.third
        encodedHolder = (list to items) to (encoded.first to encoded.second)
        if (chunkIndex >= encoded.first.size) {
            chunkIndex = (encoded.first.size - 1).coerceAtLeast(0)
        }
    }
    val currentEncoded = encodedHolder
        ?.takeIf { it.first.first == selectedList && it.first.second === vm.items }
        ?.second
    val chunks = currentEncoded?.first.orEmpty()
    val entryCount = currentEncoded?.second ?: 0
    val currentChunk = chunks
        .getOrNull(chunkIndex.coerceIn(0, (chunks.size - 1).coerceAtLeast(0)))
        ?.takeIf { SharedList.fitsQr(chunks) }
    var qrHolder by remember { mutableStateOf<Pair<String, Bitmap>?>(null) }
    LaunchedEffect(currentChunk) {
        val chunk = currentChunk ?: return@LaunchedEffect
        val bitmap = withContext(Dispatchers.Default) { qrBitmap(chunk) }
        if (bitmap != null) qrHolder = chunk to bitmap
    }
    val qrBitmap = qrHolder?.takeIf { it.first == currentChunk }?.second
    // Encode/QR-bitmap still running for the current selection (issue
    // #536): show a same-size skeleton instead of an empty gap (and a
    // misleading "0 titles" count) until the code lands.
    val qrPreparing = selectedList != null &&
        (currentEncoded == null || (currentChunk != null && qrBitmap == null))

    // Import state
    var pasteText by rememberSaveable { mutableStateOf("") }
    var scannedChunks by rememberSaveable(stateSaver = SharedListChunksSaver) {
        mutableStateOf<Map<Int, String>>(emptyMap())
    }
    var preview by remember { mutableStateOf<SharedList.Payload?>(null) }
    // The text that completed the preview, saveable so the preview can be
    // re-decoded (with the restored scanned chunks) after rotation
    // instead of persisting the whole payload.
    var previewSourceText by rememberSaveable { mutableStateOf<String?>(null) }
    var statusText by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val source = previewSourceText
        if (preview == null && source != null) {
            val restored = withContext(Dispatchers.Default) {
                SharedList.decode(source, scannedChunks)
            }
            if (restored is SharedList.DecodeResult.Ok) {
                preview = restored.payload
            } else {
                previewSourceText = null
            }
        }
    }
    val invalidText = stringResource(R.string.shared_list_invalid)
    val importedTemplate = stringResource(R.string.shared_list_imported)
    val incompleteTemplate = stringResource(R.string.shared_list_incomplete)

    fun handleImportText(text: String) {
        val merged = scannedChunks + SharedList.chunksIn(text)
        scannedChunks = merged
        when (val result = SharedList.decode(text, merged)) {
            is SharedList.DecodeResult.Ok -> {
                preview = result.payload
                previewSourceText = text
                statusText = null
            }
            is SharedList.DecodeResult.Incomplete ->
                statusText = incompleteTemplate.format(result.have, result.total)
            SharedList.DecodeResult.Invalid -> {
                // Drop accumulated chunks: keeping them wedged every
                // later import behind the bad/mismatched parts.
                scannedChunks = emptyMap()
                statusText = invalidText
            }
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            // Bounded while streaming: readBytes() first
                            // would allocate the whole picked file.
                            input.readBoundedBytes(512L * 1024)
                                .toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) statusText = invalidText else handleImportText(text)
            }
        }
    }
    val imageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) { decodeQrImage(context, uri) }
                if (decoded.isNullOrBlank()) statusText = invalidText else handleImportText(decoded)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(
            topStart = if (p.isNeoBrutalist) 8.dp else 28.dp,
            topEnd = if (p.isNeoBrutalist) 8.dp else 28.dp
        ),
        containerColor = p.elevated,
        dragHandle = { ProvideUiScaleDensity { BottomSheetDefaults.DragHandle(color = p.muted) } }
    ) {
        ProvideUiScaleDensity {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                stringResource(R.string.shared_list_title),
                color = p.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold
            )
            Text(
                stringResource(R.string.shared_list_subtitle),
                color = p.muted, fontSize = 13.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(stringResource(R.string.shared_list_tab_share), tab == 0, onClick = { tab = 0 })
                FilterChip(stringResource(R.string.shared_list_tab_import), tab == 1, onClick = { tab = 1 })
            }
            Spacer(Modifier.height(16.dp))

            if (tab == 0) {
                if (listNames.isEmpty()) {
                    Text(stringResource(R.string.shared_list_no_lists), color = p.muted, fontSize = 14.sp)
                } else {
                    FieldLabel(stringResource(R.string.shared_list_pick))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listNames.forEach { name ->
                            FilterChip(name, selectedList == name, onClick = {
                                selectedList = name
                                chunkIndex = 0
                            })
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    if (currentEncoded != null) {
                        Text(
                            stringResource(R.string.shared_list_count, entryCount),
                            color = p.muted, fontSize = 13.sp
                        )
                    }
                    if (currentEncoded != null && fittedEntryCount < entryCount) {
                        Text(
                            stringResource(
                                R.string.shared_list_truncated, fittedEntryCount, entryCount
                            ),
                            color = p.warningForeground, fontSize = 13.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (qrPreparing) {
                        // 240dp QR + 16dp padding on each side, matching
                        // the rendered code's footprint exactly.
                        QrSkeletonPlaceholder(
                            label = stringResource(R.string.loading_qr_preparing),
                            size = 272.dp,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    } else if (SharedList.fitsQr(chunks) && qrBitmap != null) {
                        Box(
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .background(Color.White, RoundedCornerShape(16.dp))
                                .padding(16.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.shared_list_qr_desc),
                                modifier = Modifier.size(240.dp)
                            )
                        }
                        if (chunks.size > 1) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.align(Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { chunkIndex = (chunkIndex - 1).coerceAtLeast(0) },
                                    enabled = chunkIndex > 0
                                ) { Text(stringResource(R.string.shared_list_prev_qr), color = p.primaryForeground) }
                                Text(
                                    stringResource(
                                        R.string.shared_list_qr_part,
                                        chunkIndex + 1, chunks.size
                                    ),
                                    color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Bold
                                )
                                TextButton(
                                    onClick = {
                                        chunkIndex = (chunkIndex + 1).coerceAtMost(chunks.size - 1)
                                    },
                                    enabled = chunkIndex < chunks.size - 1
                                ) { Text(stringResource(R.string.shared_list_next_qr), color = p.primaryForeground) }
                            }
                            Text(
                                stringResource(R.string.shared_list_qr_parts_hint),
                                color = p.muted, fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                    } else if (chunks.isNotEmpty()) {
                        Text(
                            stringResource(R.string.shared_list_too_big_qr),
                            color = p.warningForeground, fontSize = 13.sp
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, chunks.joinToString("\n"))
                                Toast.makeText(
                                    context, R.string.shared_list_copied, Toast.LENGTH_SHORT
                                ).show()
                            },
                            enabled = chunks.isNotEmpty(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.shared_list_copy_code)) }
                        Button(
                            onClick = {
                                scope.launch {
                                    shareListFile(context, selectedList.orEmpty(), chunks)
                                }
                            },
                            enabled = chunks.isNotEmpty(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.shared_list_share_file)) }
                    }
                }
            } else {
                val currentPreview = preview
                if (currentPreview == null) {
                    FieldLabel(stringResource(R.string.shared_list_paste_label))
                    SField(
                        value = pasteText,
                        onChange = { pasteText = it },
                        placeholder = stringResource(R.string.shared_list_paste_hint),
                        label = stringResource(R.string.shared_list_paste_label),
                        autoCorrect = false
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { handleImportText(pasteText) },
                        enabled = pasteText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text(stringResource(R.string.shared_list_preview_button)) }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { imageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.shared_list_scan_image)) }
                        OutlinedButton(
                            onClick = { fileLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.shared_list_open_file)) }
                    }
                    statusText?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = p.warningForeground, fontSize = 13.sp)
                    }
                } else {
                    val plan = remember(currentPreview, vm.items) {
                        SharedList.plan(currentPreview, vm.items)
                    }
                    Text(
                        stringResource(R.string.shared_list_preview_title, plan.listName),
                        color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(
                            R.string.shared_list_preview_counts,
                            plan.newTitles.size, plan.existingTitles.size, plan.alreadyInList
                        ),
                        color = p.muted, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        (plan.newTitles + plan.existingTitles).take(100).forEach { entry ->
                            Text(
                                "• ${entry.title}" +
                                    if (entry.year > 0) " (${entry.year})" else "",
                                color = p.text, fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                preview = null
                                previewSourceText = null
                                scannedChunks = emptyMap()
                                pasteText = ""
                                statusText = null
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.cancel)) }
                        Button(
                            onClick = {
                                vm.importSharedList(currentPreview)
                                Toast.makeText(
                                    context,
                                    importedTemplate.format(plan.listName),
                                    Toast.LENGTH_SHORT
                                ).show()
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.shared_list_add_button)) }
                    }
                }
            }
        }
}
    }
}

private fun qrBitmap(content: String, sizePx: Int = 720): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val pixels = IntArray(sizePx * sizePx)
    for (y in 0 until sizePx) {
        for (x in 0 until sizePx) {
            pixels[y * sizePx + x] =
                if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
}.getOrNull()

private fun decodeQrImage(context: Context, uri: Uri): String? = runCatching {
    // Bounded read + bounds-sampled decode: a full-res decode (or its
    // IntArray) of a camera photo would OOM before any cap could apply.
    val bytes = context.contentResolver.openInputStream(uri)?.use {
        it.readBoundedBytes(MAX_QR_IMAGE_BYTES)
    } ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= QR_IMAGE_MAX_DIM) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    try {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } finally {
        bitmap.recycle()
    }
}.getOrNull()

private const val MAX_QR_IMAGE_BYTES = 16L * 1024 * 1024
private const val QR_IMAGE_MAX_DIM = 2048

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("Seriee list", text)
    // The copied list is the user's library: keep it out of the
    // clipboard preview/history UI on API 33+.
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)
}

private suspend fun shareListFile(context: Context, listName: String, chunks: List<String>) {
    runCatching {
        val file = withContext(Dispatchers.IO) {
            val target = ShareFiles.uniqueFile(
                File(context.cacheDir, "shared"), "seriee-list", "txt"
            )
            target.writeText(
                "# Seriee shared list: $listName\n" + chunks.joinToString("\n") + "\n",
                Charsets.UTF_8
            )
            target
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.shared_list_share_text, listName))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(context.contentResolver, "Seriee list", uri)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.shared_list_share_file))
        )
    }
}
