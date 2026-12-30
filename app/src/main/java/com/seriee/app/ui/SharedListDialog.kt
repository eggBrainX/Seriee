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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.seriee.app.data.CustomLists
import com.seriee.app.data.MediaItem
import com.seriee.app.data.SharedList
import com.seriee.app.data.WatchStatus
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

private val StringListSaver = listSaver<List<String>, String>(
    save = { it },
    restore = { it },
)

/**
 * Shared watchlist (issue #441) with the easy create flow: build a
 * list right here (multi-select picker, drag order), start from the
 * current Library view or a tag/status/genre slice, then share it as
 * QR code(s), a file, or a copyable code with per-share privacy
 * toggles. Import previews first, then applies — existing titles
 * just join the list, new ones are added as Plan to Watch. No
 * server, no account. The wire format is unchanged for payloads
 * without the optional extras, so older builds import them as before.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SharedListDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
    /** Ids of the current Library view, for "share current view". */
    currentViewIds: List<String> = emptyList(),
    /** Pre-picked titles (Library long-press multi-select). */
    initialSelectionIds: List<String> = emptyList(),
    startInEditor: Boolean = false,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Tab/selection/import state are saveable: plain remember lost a
    // multi-part QR import (scanned chunks, paste, preview) on rotation.
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 share, 1 import
    // Share sub-screen: 0 home, 1 editor, 2 share sheet.
    var screen by rememberSaveable {
        mutableIntStateOf(if (startInEditor) 1 else 0)
    }

    val listNames = remember(vm.items) { CustomLists.names(vm.items) }
    val itemsById = remember(vm.items) { vm.items.associateBy { it.id } }

    // Editor state
    var editingOriginal by rememberSaveable { mutableStateOf<String?>(null) }
    var draftName by rememberSaveable { mutableStateOf("") }
    var selectedIds by rememberSaveable(stateSaver = StringListSaver) {
        mutableStateOf(initialSelectionIds.distinct())
    }
    var editorQuery by rememberSaveable { mutableStateOf("") }
    var sliceOpen by rememberSaveable { mutableStateOf(false) }

    fun openEditor(name: String, ids: List<String>, original: String?) {
        draftName = name
        selectedIds = ids.distinct().filter { it in itemsById }
        editingOriginal = original
        editorQuery = ""
        screen = 1
    }

    // Share-sheet state
    var shareName by rememberSaveable { mutableStateOf("") }
    var shareIds by rememberSaveable(stateSaver = StringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    var includeProgress by rememberSaveable { mutableStateOf(false) }
    var includeRating by rememberSaveable { mutableStateOf(true) }
    var includeNotes by rememberSaveable { mutableStateOf(false) }
    var chunkIndex by rememberSaveable { mutableIntStateOf(0) }

    fun openShare(name: String, ids: List<String>) {
        shareName = name
        shareIds = ids.distinct()
        chunkIndex = 0
        screen = 2
    }

    // Encode + QR bitmap run off the main thread. Holders are keyed by
    // exactly what they were computed for, so a stale code/QR for a
    // previous list, selection, or privacy choice is never shown.
    val shareOptions = SharedList.ShareOptions(
        includeProgress = includeProgress,
        includeRating = includeRating,
        includeNotes = includeNotes,
    )
    var fittedEntryCount by remember { mutableStateOf(0) }
    var encodedHolder by remember {
        mutableStateOf<Pair<String, Pair<List<String>, Int>>?>(null)
    }
    val encodeKey = remember(shareName, shareIds, shareOptions, vm.items) {
        "$shareName|${shareIds.joinToString(",")}|$shareOptions|${vm.items.size}|" +
            vm.items.sumOf { it.updatedAt }
    }
    LaunchedEffect(encodeKey) {
        if (screen != 2) return@LaunchedEffect
        val items = shareIds.mapNotNull { itemsById[it] }
        val encoded = withContext(Dispatchers.Default) {
            val payload = SharedList.payloadForItems(shareName, items, shareOptions)
            Triple(
                SharedList.encode(payload),
                payload.totalCount,
                SharedList.fittedPayload(payload).entries.size
            )
        }
        fittedEntryCount = encoded.third
        encodedHolder = encodeKey to (encoded.first to encoded.second)
        if (chunkIndex >= encoded.first.size) {
            chunkIndex = (encoded.first.size - 1).coerceAtLeast(0)
        }
    }
    val currentEncoded = encodedHolder?.takeIf { it.first == encodeKey }?.second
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
    val qrPreparing = screen == 2 &&
        (currentEncoded == null || (currentChunk != null && qrBitmap == null))

    // Import state
    var pasteText by rememberSaveable { mutableStateOf("") }
    var scannedChunks by rememberSaveable(stateSaver = SharedListChunksSaver) {
        mutableStateOf<Map<Int, String>>(emptyMap())
    }
    var preview by remember { mutableStateOf<SharedList.Payload?>(null) }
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
    val savedTemplate = stringResource(R.string.shared_list_saved)
    val duplicatedTemplate = stringResource(R.string.shared_list_duplicated)
    val copySuffix = stringResource(R.string.shared_list_copy_suffix)
    val currentViewName = stringResource(R.string.shared_list_current_view, currentViewIds.size)
    val currentViewListName = stringResource(R.string.shared_list_current_view_name)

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
        containerColor = if (p.isGlass) {
            p.surface.copy(alpha = if (p.isLight) 0.90f else 0.84f)
        } else {
            p.surface
        },
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) {
            0.dp
        } else {
            BottomSheetDefaults.Elevation
        },
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = { ProvideUiScaleDensity { SheetDragHandle() } }
    ) {
        ProvideUiScaleDensity {
        LiquidSheetHost {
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

            if (tab == 1) {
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
                    // Plan off the main thread (hunt10 H1).
                    val planState = produceState<SharedList.Plan?>(
                        initialValue = null, currentPreview, vm.items
                    ) {
                        value = withContext(Dispatchers.Default) {
                            SharedList.plan(currentPreview, vm.items)
                        }
                    }
                    val plan = planState.value
                    if (plan == null) {
                        Text(
                            stringResource(R.string.shared_list_preview_loading),
                            color = p.muted, fontSize = 13.sp
                        )
                    } else {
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
                        plan.newTitles.take(100).forEach { entry ->
                            Text(
                                "• ${entry.title}" +
                                    if (entry.year > 0) " (${entry.year})" else "",
                                color = p.text, fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                            // Seeded values for new titles (hunt10 M4).
                            val seededStatus = com.seriee.app.data.WatchStatus
                                .entries.firstOrNull { it.name == entry.status }
                            Text(
                                stringResource(
                                    R.string.shared_list_seeded_detail,
                                    stringResource(
                                        (seededStatus
                                            ?: com.seriee.app.data.WatchStatus.PlanToWatch)
                                            .labelRes
                                    ),
                                    if (seededStatus != null) entry.watchedEp else 0,
                                    entry.totalEp,
                                    entry.rating
                                ),
                                color = p.muted, fontSize = 12.sp,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                            if (entry.note.isNotBlank()) {
                                Text(
                                    stringResource(
                                        R.string.shared_list_seeded_note,
                                        entry.note
                                    ),
                                    color = p.muted, fontSize = 12.sp,
                                    modifier = Modifier.padding(start = 12.dp)
                                )
                            }
                        }
                        plan.existingTitles.take(100).forEach { entry ->
                            Text(
                                "• ${entry.title}" +
                                    if (entry.year > 0) " (${entry.year})" else "",
                                color = p.text, fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        if (plan.existingTitles.isNotEmpty()) {
                            Text(
                                stringResource(R.string.shared_list_existing_note),
                                color = p.muted, fontSize = 12.sp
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
            } else when (screen) {
                1 -> {
                    // ---- Editor: name + multi-select + drag order ----
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { screen = 0 }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.shared_list_back),
                                tint = p.text
                            )
                        }
                        Text(
                            stringResource(
                                if (editingOriginal == null) {
                                    R.string.shared_list_editor_title_new
                                } else R.string.shared_list_editor_title_edit
                            ),
                            color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    FieldLabel(stringResource(R.string.shared_list_name_label))
                    SField(
                        value = draftName,
                        onChange = { draftName = it.take(CustomLists.MAX_NAME_CHARS) },
                        placeholder = stringResource(R.string.shared_list_name_hint),
                        label = stringResource(R.string.shared_list_name_label)
                    )
                    val nameTaken = draftName.trim().isNotEmpty() &&
                        listNames.any {
                            it.equals(draftName.trim(), ignoreCase = true) &&
                                !it.equals(editingOriginal ?: "", ignoreCase = true)
                        }
                    if (nameTaken) {
                        Text(
                            stringResource(R.string.shared_list_name_taken),
                            color = p.warningForeground, fontSize = 13.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    SField(
                        value = editorQuery,
                        onChange = { editorQuery = it },
                        placeholder = stringResource(R.string.shared_list_search_hint),
                        label = stringResource(R.string.shared_list_search_hint)
                    )
                    val filtered = remember(vm.items, editorQuery) {
                        val q = editorQuery.trim().lowercase()
                        if (q.isEmpty()) vm.items
                        else vm.items.filter {
                            it.title.lowercase().contains(q) ||
                                it.altTitles.any { alt -> alt.lowercase().contains(q) } ||
                                it.tags.any { tag -> tag.lowercase().contains(q) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = {
                                selectedIds = (selectedIds + filtered.map { it.id }).distinct()
                            },
                            enabled = filtered.isNotEmpty()
                        ) {
                            Text(
                                stringResource(
                                    R.string.shared_list_select_all, filtered.size
                                ),
                                color = p.primaryForeground
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            stringResource(
                                R.string.shared_list_selected_count, selectedIds.size
                            ),
                            color = p.muted, fontSize = 13.sp
                        )
                    }
                    Text(
                        stringResource(R.string.shared_list_drag_hint),
                        color = p.muted, fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    // Selected, in list order, drag to reorder.
                    selectedIds.forEachIndexed { index, id ->
                        val item = itemsById[id] ?: return@forEachIndexed
                        SelectedTitleRow(
                            item = item,
                            canMoveUp = index > 0,
                            canMoveDown = index < selectedIds.lastIndex,
                            onMove = { delta ->
                                val target = index + delta
                                if (target in selectedIds.indices) {
                                    selectedIds = selectedIds.toMutableList().apply {
                                        val moved = removeAt(index)
                                        add(target, moved)
                                    }
                                }
                            },
                            onRemove = { selectedIds = selectedIds - id }
                        )
                    }
                    // Unselected matches to add.
                    val unselected = filtered.filter { it.id !in selectedIds }
                    if (unselected.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        unselected.take(100).forEach { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable(role = Role.Checkbox) {
                                        selectedIds = selectedIds + item.id
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Poster(item.poster, Modifier.size(width = 34.dp, height = 48.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    item.title,
                                    color = p.text, fontSize = 14.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Filled.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = p.muted,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    val canSave = draftName.trim().isNotEmpty() &&
                        selectedIds.isNotEmpty() && !nameTaken
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                vm.saveCustomList(
                                    draftName.trim(), selectedIds, editingOriginal
                                )
                                Toast.makeText(
                                    context,
                                    savedTemplate.format(draftName.trim()),
                                    Toast.LENGTH_SHORT
                                ).show()
                                screen = 0
                            },
                            enabled = canSave,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.shared_list_save_only)) }
                        Button(
                            onClick = {
                                val name = draftName.trim()
                                vm.saveCustomList(name, selectedIds, editingOriginal)
                                openShare(name, selectedIds)
                            },
                            enabled = canSave,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text(
                                stringResource(
                                    R.string.shared_list_save_share, selectedIds.size
                                )
                            )
                        }
                    }
                }
                2 -> {
                    // ---- Share sheet: cover, privacy, QR/file/code ----
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { screen = 0 }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.shared_list_back),
                                tint = p.text
                            )
                        }
                        Text(
                            shareName,
                            color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            openEditor(shareName, shareIds, shareName)
                        }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.shared_list_edit),
                                tint = p.text
                            )
                        }
                    }
                    ListCoverCollage(
                        posters = shareIds.mapNotNull { itemsById[it]?.poster },
                        modifier = Modifier.fillMaxWidth().height(150.dp)
                    )
                    Spacer(Modifier.height(10.dp))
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
                    Spacer(Modifier.height(8.dp))
                    FieldLabel(stringResource(R.string.shared_list_privacy_title))
                    PrivacyToggle(
                        label = stringResource(R.string.shared_list_include_progress),
                        checked = includeProgress,
                        onChange = { includeProgress = it }
                    )
                    PrivacyToggle(
                        label = stringResource(R.string.shared_list_include_rating),
                        checked = includeRating,
                        onChange = { includeRating = it }
                    )
                    PrivacyToggle(
                        label = stringResource(R.string.shared_list_include_notes),
                        checked = includeNotes,
                        onChange = { includeNotes = it }
                    )
                    Spacer(Modifier.height(12.dp))
                    if (qrPreparing) {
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
                                scope.launch { shareListFile(context, shareName, chunks) }
                            },
                            enabled = chunks.isNotEmpty(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.shared_list_share_file)) }
                    }
                }
                else -> {
                    // ---- Home: create / current view / slice / saved ----
                    Button(
                        onClick = { openEditor("", emptyList(), null) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) { Text(stringResource(R.string.shared_list_create)) }
                    if (currentViewIds.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                openEditor(
                                    currentViewListName,
                                    currentViewIds,
                                    null
                                )
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) {
                            Column {
                                Text(currentViewName)
                                Text(
                                    stringResource(R.string.shared_list_current_view_desc),
                                    fontSize = 12.sp, color = p.muted
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { sliceOpen = !sliceOpen },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) {
                        Column {
                            Text(stringResource(R.string.shared_list_from_slice))
                            Text(
                                stringResource(R.string.shared_list_from_slice_desc),
                                fontSize = 12.sp, color = p.muted
                            )
                        }
                    }
                    if (sliceOpen) {
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WatchStatus.entries.forEach { status ->
                                val ids = vm.items.filter { it.status == status }
                                    .map { it.id }
                                val label = stringResource(status.labelRes)
                                if (ids.isNotEmpty()) {
                                    FilterChip(
                                        "$label (${ids.size})",
                                        false,
                                        onClick = { openEditor(label, ids, null) }
                                    )
                                }
                            }
                            val tags = remember(vm.items) {
                                vm.items.flatMap { it.tags }
                                    .map { it.trim() }.filter { it.isNotEmpty() }
                                    .distinctBy { it.lowercase() }
                                    .sortedBy { it.lowercase() }
                            }
                            tags.forEach { tag ->
                                val ids = vm.items.filter { item ->
                                    item.tags.any { it.equals(tag, ignoreCase = true) }
                                }.map { it.id }
                                FilterChip(
                                    "$tag (${ids.size})",
                                    false,
                                    onClick = { openEditor(tag, ids, null) }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        stringResource(R.string.shared_list_my_lists),
                        color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    if (listNames.isEmpty()) {
                        Text(
                            stringResource(R.string.shared_list_no_lists_easy),
                            color = p.muted, fontSize = 14.sp
                        )
                    } else {
                        val membersByList = remember(vm.items, listNames) {
                            listNames.associateWith { name ->
                                CustomLists.members(name, vm.items)
                            }
                        }
                        listNames.forEach { name ->
                            val members = membersByList[name].orEmpty()
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .clickable(role = Role.Button) {
                                        openShare(name, members.map { it.id })
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ListCoverCollage(
                                    posters = members.map { it.poster },
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        name,
                                        color = p.text, fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        stringResource(
                                            R.string.shared_list_count, members.size
                                        ),
                                        color = p.muted, fontSize = 13.sp
                                    )
                                }
                                IconButton(onClick = {
                                    openEditor(name, members.map { it.id }, name)
                                }) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = stringResource(
                                            R.string.shared_list_edit
                                        ),
                                        tint = p.text
                                    )
                                }
                                IconButton(onClick = {
                                    vm.duplicateCustomList(name, copySuffix)?.let { created ->
                                        Toast.makeText(
                                            context,
                                            duplicatedTemplate.format(created),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }) {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = stringResource(
                                            R.string.shared_list_duplicate
                                        ),
                                        tint = p.text
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        }
    }
}

/** Auto cover: up to four posters in a 2x2 collage (fewer = larger). */
@Composable
private fun ListCoverCollage(posters: List<String>, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shown = posters.filter { it.isNotBlank() }.take(4)
    Box(
        modifier
            .themedSurface(RoundedCornerShape(16.dp), p.card)
            .semantics {
                contentDescription = ""
            }
    ) {
        if (shown.isEmpty()) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Text("Seriee", color = p.muted, fontWeight = FontWeight.Bold)
            }
        } else {
            Column(Modifier.matchParentSize()) {
                shown.chunked(2).forEach { rowPosters ->
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        rowPosters.forEach { poster ->
                            Poster(
                                poster,
                                Modifier.weight(1f).fillMaxHeight(),
                                shape = RoundedCornerShape(0.dp)
                            )
                        }
                        if (rowPosters.size == 1 && shown.size > 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = p.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** One selected title in the editor: drag handle + move/remove. */
@Composable
private fun SelectedTitleRow(
    item: MediaItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    var dragAccum by remember(item.id) { mutableFloatStateOf(0f) }
    val rowHeightPx = with(density) { 64.dp.toPx() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.DragHandle,
            contentDescription = item.title,
            tint = p.muted,
            modifier = Modifier
                .size(48.dp)
                .padding(12.dp)
                .pointerInput(item.id) {
                    detectVerticalDragGestures(
                        onDragEnd = { dragAccum = 0f },
                        onDragCancel = { dragAccum = 0f },
                    ) { change, dragAmount ->
                        change.consume()
                        dragAccum += dragAmount
                        when {
                            dragAccum > rowHeightPx -> {
                                onMove(1)
                                dragAccum = 0f
                            }
                            dragAccum < -rowHeightPx -> {
                                onMove(-1)
                                dragAccum = 0f
                            }
                        }
                    }
                }
        )
        Poster(item.poster, Modifier.size(width = 34.dp, height = 48.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            item.title,
            color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
            Icon(
                Icons.Filled.KeyboardArrowUp,
                contentDescription = stringResource(
                    R.string.shared_list_move_up, item.title
                ),
                tint = if (canMoveUp) p.text else p.muted
            )
        }
        IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(
                    R.string.shared_list_move_down, item.title
                ),
                tint = if (canMoveDown) p.text else p.muted
            )
        }
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = p.primaryForeground,
            modifier = Modifier.size(24.dp)
        )
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Filled.Close,
                contentDescription = item.title,
                tint = p.muted
            )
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
            com.seriee.app.shareChooser(intent, context.getString(R.string.shared_list_share_file))
        )
    }
}
