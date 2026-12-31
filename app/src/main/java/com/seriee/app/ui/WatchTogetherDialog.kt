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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.WatchTogetherSync
import com.seriee.app.data.readBoundedBytes
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saveable id set (selection / known candidates) as a flat string list. */
private val WatchTogetherIdSetSaver = listSaver<Set<String>, String>(
    save = { it.toList() },
    restore = { it.toSet() },
)

/**
 * Watch-together sync (issue #448): exchange progress for shared
 * titles with another Seriee phone by QR code, pasted text or file.
 * No account, no server; importing always previews first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchTogetherDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val candidates = remember(vm.items) {
        vm.items.filter {
            it.status == WatchStatus.Watching || it.status == WatchStatus.OnHold
        }
    }
    // Selection is keyed by candidate id and reconciled against the
    // candidate ids, NOT remember(candidates): vm.items gets a new list
    // identity on every background refresh, which used to reset the
    // selection to all-checked and silently re-include titles the user
    // had unchecked in the shared packet. Ids seen for the first time
    // default to checked; known ids keep the user's toggle; ids that
    // leave the candidate set are dropped. Both sets are saveable so
    // rotation keeps the toggles too.
    var selected by rememberSaveable(stateSaver = WatchTogetherIdSetSaver) {
        mutableStateOf<Set<String>>(emptySet())
    }
    var knownIds by rememberSaveable(stateSaver = WatchTogetherIdSetSaver) {
        mutableStateOf<Set<String>>(emptySet())
    }
    val candidateIds = remember(candidates) { candidates.map { it.id }.toSet() }
    LaunchedEffect(candidateIds) {
        val genuinelyNew = candidateIds - knownIds
        selected = (selected intersect candidateIds) + genuinelyNew
        knownIds = candidateIds
    }
    // What would actually be shared right now (reconcile effect may not
    // have run yet for a just-changed candidate list).
    val effectiveSelected = selected intersect candidateIds
    var showQr by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<WatchTogetherSync.Preview?>(null) }
    var loadingPreview by remember { mutableStateOf(false) }
    val invalidPacket = stringResource(R.string.watch_together_invalid)
    val copiedText = stringResource(R.string.watch_together_copied)
    val qrTooBig = stringResource(R.string.watch_together_qr_too_big)
    val appliedFormat = stringResource(R.string.watch_together_applied)
    val changeLabels = mapOf(
        "progress" to stringResource(R.string.watch_together_change_progress),
        "rating" to stringResource(R.string.watch_together_change_rating),
        "status" to stringResource(R.string.watch_together_change_status),
        "rewatch" to stringResource(R.string.watch_together_change_rewatch)
    )
    // Detail-line formats are hoisted as resources (not read through
    // LocalContext inside the non-composable buildList below) so they
    // stay configuration-aware.
    val detailRatingFormat = stringResource(R.string.watch_together_detail_rating)
    val detailStatusFormat = stringResource(R.string.watch_together_detail_status)
    val detailEpisodeRatingsFormat =
        stringResource(R.string.watch_together_detail_episode_ratings)
    val detailSeasonRatingsFormat =
        stringResource(R.string.watch_together_detail_season_ratings)
    val detailRewatchFormat = stringResource(R.string.watch_together_detail_rewatch)
    val titleMatchNote = stringResource(R.string.watch_together_title_match_note)
    val statusLabels = mapOf(
        WatchStatus.Watching to stringResource(R.string.status_watching),
        WatchStatus.Completed to stringResource(R.string.status_completed),
        WatchStatus.PlanToWatch to stringResource(R.string.status_plan_to_watch),
        WatchStatus.ComingSoon to stringResource(R.string.status_coming_soon),
        WatchStatus.OnHold to stringResource(R.string.status_on_hold),
        WatchStatus.Dropped to stringResource(R.string.status_dropped)
    )

    fun packetText(): String = WatchTogetherSync.encode(
        WatchTogetherSync.packetFrom(
            // Candidates only: a title that left Watching/On Hold since
            // it was checked must not ride along in the packet.
            candidates.filter { it.id in effectiveSelected },
            System.currentTimeMillis()
        )
    )

    fun loadPacket(text: String) {
        // Decode + preview off the main thread (hunt10 H1).
        val itemsSnapshot = vm.items
        loadingPreview = true
        scope.launch {
            val built = withContext(Dispatchers.Default) {
                val packet = WatchTogetherSync.decode(text)
                if (packet == null || packet.titles.isEmpty()) null
                else WatchTogetherSync.preview(itemsSnapshot, packet)
            }
            loadingPreview = false
            if (built == null) {
                Toast.makeText(context, invalidPacket, Toast.LENGTH_LONG).show()
            } else {
                preview = built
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
                            // allocated the whole picked file.
                            input.readBoundedBytes(WatchTogetherSync.MAX_PACKET_CHARS.toLong())
                                .toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (text == null) {
                    Toast.makeText(context, invalidPacket, Toast.LENGTH_LONG).show()
                } else {
                    loadPacket(text)
                }
            }
        }
    }
    val qrImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            input.readBoundedBytes(16L * 1024 * 1024)
                        } ?: return@runCatching null
                        // Bounds-sampled decode + recycle: a full-res
                        // camera photo would OOM in the pixel array.
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                            return@runCatching null
                        }
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                            ?: return@runCatching null
                        try {
                            decodeQrBitmap(bitmap)
                        } finally {
                            bitmap.recycle()
                        }
                    }.getOrNull()
                }
                if (text == null) {
                    Toast.makeText(context, invalidPacket, Toast.LENGTH_LONG).show()
                } else {
                    loadPacket(text)
                }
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
        tonalElevation = if (p.isNeoBrutalist) 0.dp else BottomSheetDefaults.Elevation,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = { ProvideUiScaleDensity { SheetDragHandle() } }
    ) {
        ProvideUiScaleDensity {
        LiquidSheetHost {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    stringResource(R.string.watch_together_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.text
                )
                Text(
                    stringResource(R.string.watch_together_desc),
                    fontSize = 13.sp,
                    color = p.muted
                )

                if (loadingPreview) {
                    Text(
                        stringResource(R.string.watch_together_loading_preview),
                        fontSize = 13.sp,
                        color = p.muted
                    )
                }
                val currentPreview = preview
                if (currentPreview != null) {
                    Text(
                        stringResource(
                            R.string.watch_together_preview_summary,
                            currentPreview.matchedCount,
                            currentPreview.changedCount,
                            currentPreview.unmatchedCount
                        ),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    currentPreview.rows.forEach { row ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .themedSurface(RoundedCornerShape(14.dp), p.card)
                                .padding(12.dp)
                        ) {
                            Text(
                                row.incoming.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text
                            )
                            Text(
                                when {
                                    !row.matched ->
                                        stringResource(R.string.watch_together_unmatched)
                                    !row.hasChanges ->
                                        stringResource(R.string.watch_together_no_change)
                                    else -> row.changes.joinToString(" • ") { change ->
                                        changeLabels[change] ?: change
                                    } + "  ·  " + stringResource(
                                        R.string.watch_together_progress_line,
                                        row.local?.watchedEpisodes ?: 0,
                                        row.local?.totalEpisodes ?: 0,
                                        row.incoming.watchedEpisodes,
                                        row.incoming.seasons.sumOf { it.totalEp },
                                    )
                                },
                                fontSize = 12.sp,
                                color = p.muted
                            )
                            val localItem = row.local
                            val mergedItem = row.merged
                            if (localItem != null && mergedItem != null &&
                                row.hasChanges
                            ) {
                                val details = buildList {
                                    if (mergedItem.rating != localItem.rating) {
                                        add(
                                            detailRatingFormat.format(
                                                localItem.rating, mergedItem.rating
                                            )
                                        )
                                    }
                                    if (mergedItem.status != localItem.status) {
                                        add(
                                            detailStatusFormat.format(
                                                statusLabels[localItem.status]
                                                    ?: localItem.status.name,
                                                statusLabels[mergedItem.status]
                                                    ?: mergedItem.status.name
                                            )
                                        )
                                    }
                                    if (mergedItem.episodeRatings !=
                                        localItem.episodeRatings
                                    ) {
                                        add(
                                            detailEpisodeRatingsFormat.format(
                                                localItem.episodeRatings.size,
                                                mergedItem.episodeRatings.size
                                            )
                                        )
                                    }
                                    if (mergedItem.seasonRatings !=
                                        localItem.seasonRatings
                                    ) {
                                        add(
                                            detailSeasonRatingsFormat.format(
                                                localItem.seasonRatings.size,
                                                mergedItem.seasonRatings.size
                                            )
                                        )
                                    }
                                    if (mergedItem.rewatchCount !=
                                        localItem.rewatchCount
                                    ) {
                                        add(
                                            detailRewatchFormat.format(
                                                localItem.rewatchCount,
                                                mergedItem.rewatchCount
                                            )
                                        )
                                    }
                                    if (row.titleOnlyMatch) {
                                        add(
                                            titleMatchNote
                                        )
                                    }
                                }
                                details.forEach { detail ->
                                    Text(
                                        detail,
                                        fontSize = 12.sp,
                                        color = p.muted
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.watch_together_anilist_note),
                        fontSize = 12.sp,
                        color = p.muted
                    )
                    PrimaryButton(
                        text = stringResource(R.string.watch_together_apply),
                        enabled = currentPreview.changedCount > 0,
                        onClick = {
                            vm.applyWatchTogether(currentPreview.packet) { changed ->
                                Toast.makeText(
                                    context,
                                    appliedFormat.format(changed),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            onDismiss()
                        }
                    )
                    SecondaryButton(
                        text = stringResource(R.string.cancel),
                        onClick = { preview = null }
                    )
                } else {
                    Text(
                        stringResource(R.string.watch_together_send_title),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    if (candidates.isEmpty()) {
                        Text(
                            stringResource(R.string.watch_together_no_candidates),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                    } else {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            candidates.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .toggleable(
                                            value = item.id in selected,
                                            role = Role.Checkbox
                                        ) { checked ->
                                            selected = if (checked) {
                                                selected + item.id
                                            } else {
                                                selected - item.id
                                            }
                                            showQr = false
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = item.id in selected,
                                        onCheckedChange = null
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        item.title,
                                        fontSize = 14.sp,
                                        color = p.text,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${item.watchedEpisodes}/${item.totalEpisodes}",
                                        fontSize = 12.sp,
                                        color = p.muted
                                    )
                                }
                            }
                        }
                    }

                    if (showQr) {
                        // Encode off the main thread behind a same-size
                        // skeleton (issue #536): packet + 720px QR bitmap
                        // used to run synchronously in composition. The
                        // holder is keyed by the exact selection/candidates
                        // it was computed for, so a stale QR is never shown
                        // while its replacement encodes.
                        var qrHolder by remember {
                            mutableStateOf<Pair<Pair<Set<String>, List<MediaItem>>, Bitmap?>?>(null)
                        }
                        LaunchedEffect(effectiveSelected, candidates) {
                            val selectedSnapshot = effectiveSelected
                            val candidatesSnapshot = candidates
                            val bitmap = withContext(Dispatchers.Default) {
                                runCatching {
                                    encodeQrBitmap(
                                        WatchTogetherSync.encode(
                                            WatchTogetherSync.packetFrom(
                                                candidatesSnapshot.filter {
                                                    it.id in selectedSnapshot
                                                },
                                                System.currentTimeMillis()
                                            )
                                        )
                                    )
                                }.getOrNull()
                            }
                            qrHolder = (selectedSnapshot to candidatesSnapshot) to bitmap
                        }
                        val qrReady = qrHolder?.takeIf {
                            it.first.first == effectiveSelected &&
                                it.first.second === candidates
                        }
                        val qr = qrReady?.second
                        if (qrReady == null) {
                            QrSkeletonPlaceholder(
                                label = stringResource(R.string.loading_qr_preparing),
                                size = 260.dp,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        } else if (qr == null) {
                            Text(qrTooBig, fontSize = 13.sp, color = p.dangerForeground)
                        } else {
                            Image(
                                bitmap = qr.asImageBitmap(),
                                contentDescription = stringResource(
                                    R.string.watch_together_qr_desc
                                ),
                                modifier = Modifier
                                    .size(260.dp)
                                    .align(Alignment.CenterHorizontally)
                                    .background(Color.White, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            )
                        }
                    }

                    // Count what the packet would actually carry: the
                    // effective (reconciled) candidate selection, not
                    // the raw selection over the whole library (#555).
                    val fittedTitles = remember(effectiveSelected, candidates) {
                        WatchTogetherSync.fittedPacket(
                            WatchTogetherSync.packetFrom(
                                candidates.filter { it.id in effectiveSelected },
                                System.currentTimeMillis()
                            )
                        ).titles.size
                    }
                    if (fittedTitles < effectiveSelected.size) {
                        Text(
                            stringResource(
                                R.string.watch_together_truncated,
                                fittedTitles, effectiveSelected.size
                            ),
                            fontSize = 13.sp, color = p.dangerForeground
                        )
                    }
                    PrimaryButton(
                        text = stringResource(R.string.watch_together_show_qr),
                        enabled = effectiveSelected.isNotEmpty(),
                        onClick = { showQr = !showQr }
                    )
                    SecondaryButton(
                        text = stringResource(R.string.watch_together_share_file),
                        onClick = {
                            if (effectiveSelected.isEmpty()) return@SecondaryButton
                            scope.launch {
                                val text = packetText()
                                val file = withContext(Dispatchers.IO) {
                                    val dir = File(context.cacheDir, "shared")
                                    ShareFiles.uniqueFile(
                                        dir, "seriee-watch-together", "json"
                                    ).also { it.writeText(text) }
                                }
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    clipData = ClipData.newRawUri(file.name, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    com.seriee.app.shareChooser(intent, null)
                                )
                            }
                        }
                    )
                    SecondaryButton(
                        text = stringResource(R.string.watch_together_copy),
                        onClick = {
                            if (effectiveSelected.isEmpty()) return@SecondaryButton
                            val clipboard = context.getSystemService(
                                Context.CLIPBOARD_SERVICE
                            ) as ClipboardManager
                            val clip = ClipData.newPlainText(
                                "Seriee watch together", packetText()
                            )
                            // The packet carries watch progress: keep it
                            // out of clipboard preview/history on API 33+.
                            if (android.os.Build.VERSION.SDK_INT >= 33) {
                                clip.description.extras =
                                    android.os.PersistableBundle().apply {
                                        putBoolean(
                                            android.content.ClipDescription
                                                .EXTRA_IS_SENSITIVE,
                                            true,
                                        )
                                    }
                            }
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
                        }
                    )

                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.watch_together_receive_title),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    SField(
                        value = pasteText,
                        onChange = { pasteText = it },
                        placeholder = stringResource(R.string.watch_together_paste_hint),
                        label = stringResource(R.string.watch_together_paste_label)
                    )
                    PrimaryButton(
                        text = stringResource(R.string.watch_together_preview),
                        enabled = pasteText.isNotBlank(),
                        onClick = { loadPacket(pasteText) }
                    )
                    SecondaryButton(
                        text = stringResource(R.string.watch_together_import_file),
                        onClick = {
                            fileLauncher.launch(
                                arrayOf("application/json", "text/plain", "*/*")
                            )
                        }
                    )
                    SecondaryButton(
                        text = stringResource(R.string.watch_together_import_qr_image),
                        onClick = { qrImageLauncher.launch("image/*") }
                    )
                }
            }
        }
}
    }
}

private fun encodeQrBitmap(text: String, size: Int = 720): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) {
        for (y in 0 until size) {
            bitmap.setPixel(
                x, y,
                if (matrix[x, y]) android.graphics.Color.BLACK
                else android.graphics.Color.WHITE
            )
        }
    }
    return bitmap
}

private fun decodeQrBitmap(bitmap: Bitmap): String? {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    return runCatching {
        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }.getOrNull()
}
