package com.seriee.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.ScreenshotOcr
import com.seriee.app.data.ScreenshotTitles
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ScreenshotRow(val title: String, val checked: Boolean = true)

private enum class ScreenshotPhase {
    Pick, Preparing, Recognizing, Confirm, Reviewing, AutoAdding, Done
}

/** One OCR candidate under review with its ranked metadata hits. */
private data class ReviewEntry(
    val candidate: String,
    val hits: List<ScreenshotTitles.ScoredCandidate>,
    /** Index into [hits] the user picked, or -1 for "do not add". */
    val picked: Int,
)

private val ScreenshotRowsSaver = listSaver<SnapshotStateList<ScreenshotRow>, String>(
    save = { rows -> rows.flatMap { listOf(it.title, it.checked.toString()) } },
    restore = { saved ->
        mutableStateListOf<ScreenshotRow>().apply {
            saved.chunked(2).forEach { pair ->
                if (pair.size == 2) add(ScreenshotRow(pair[0], pair[1].toBoolean()))
            }
        }
    },
)

private val ScreenshotStringListSaver = listSaver<List<String>, String>(
    save = { it },
    restore = { it },
)

private const val MAX_QUEUE_IMAGES = 30
private const val MAX_IMAGE_BYTES = 25L * 1024 * 1024

/**
 * Read titles from images (poster / screenshot OCR), one image or a
 * whole shared batch processed sequentially: Gambar 1/N, review the
 * candidates with a confidence each, add / skip / back, or add every
 * confident match in the rest of the queue.
 *
 * Privacy shape: OCR is fully on-device (bundled ML Kit script
 * models). Images are copied into the app-private cache only so a
 * batch survives rotation/process death and a share grant expiring;
 * the copies are deleted when the queue finishes or is dismissed and
 * never leave the device. Only title strings the user confirms are
 * sent to the usual metadata sources for matching.
 */
@Composable
fun ScreenshotImportDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
    initialUris: List<Uri> = emptyList(),
    onInitialUrisConsumed: () -> Unit = {},
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var phase by rememberSaveable { mutableStateOf(ScreenshotPhase.Pick) }
    var errorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    // Queue of app-private cache copies + position: saveable, so a
    // batch resumes at the same image after rotation/process death.
    var queuePaths by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    var queueIndex by rememberSaveable { mutableIntStateOf(0) }
    var rows by rememberSaveable(stateSaver = ScreenshotRowsSaver) {
        mutableStateOf(mutableStateListOf<ScreenshotRow>())
    }
    var added by rememberSaveable { mutableIntStateOf(0) }
    var skipped by rememberSaveable { mutableIntStateOf(0) }
    var unmatched by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    var stopRequested by rememberSaveable { mutableStateOf(false) }
    // Review entries hold MetadataResults; not saveable, so a restore
    // mid-review falls back to Confirm with the rows intact.
    var review by remember { mutableStateOf<List<ReviewEntry>>(emptyList()) }
    var reviewBusy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var generation by remember { mutableIntStateOf(0) }

    val addedLabel = stringResource(R.string.screenshot_import_added)
    val skippedLabel = stringResource(R.string.screenshot_import_skipped)
    val unmatchedLabel = stringResource(R.string.screenshot_import_unmatched)
    val summary = buildString {
        append("$addedLabel: $added")
        if (skipped > 0) append("\n$skippedLabel: $skipped")
        if (unmatched.isNotEmpty()) {
            append("\n$unmatchedLabel: ${unmatched.joinToString(", ")}")
        }
    }

    fun cacheDir(): File = File(context.cacheDir, "ocr-queue").apply { mkdirs() }

    fun cleanupQueue() {
        queuePaths.forEach { runCatching { File(it).delete() } }
    }

    fun dismiss() {
        job?.cancel()
        cleanupQueue()
        onDismiss()
    }

    /** Adds [hit] unless the library (or this batch) already has it. */
    fun addHit(hit: MetadataResult, candidate: String): Boolean {
        val existingKeys = vm.items.map { it.source to it.sourceId }.toSet()
        val existingTitles = vm.items.map { ScreenshotTitles.normalize(it.title) }.toSet()
        return when {
            (hit.source to hit.sourceId) in existingKeys -> { skipped++; false }
            ScreenshotTitles.normalize(hit.title) in existingTitles -> { skipped++; false }
            ScreenshotTitles.normalize(candidate) in existingTitles -> { skipped++; false }
            else -> { vm.addFromMetadata(hit); added++; true }
        }
    }

    suspend fun ocrCandidates(path: String, focusX: Float? = null, focusY: Float? = null): List<String> {
        val decoded = withContext(Dispatchers.IO) { decodeBoundedFile(File(path)) }
            ?: return emptyList()
        val lines = withContext(Dispatchers.Default) {
            ScreenshotOcr.recognizeLines(decoded.first, decoded.second, focusX, focusY)
        }
        decoded.first.recycle()
        return ScreenshotTitles.extract(lines)
    }

    fun processCurrent(focusX: Float? = null, focusY: Float? = null) {
        val path = queuePaths.getOrNull(queueIndex) ?: run {
            phase = ScreenshotPhase.Done
            return
        }
        val gen = ++generation
        phase = ScreenshotPhase.Recognizing
        errorRes = null
        job = scope.launch {
            try {
                val candidates = ocrCandidates(path, focusX, focusY)
                if (gen != generation) return@launch
                if (focusX != null) {
                    // Tapped-region read merges into the existing rows
                    // instead of replacing edits the user already made.
                    val known = rows.map { ScreenshotTitles.normalize(it.title) }.toSet()
                    rows.addAll(
                        candidates
                            .filter { ScreenshotTitles.normalize(it) !in known }
                            .map { ScreenshotRow(it) }
                    )
                } else {
                    rows.clear()
                    rows.addAll(candidates.map { ScreenshotRow(it) })
                }
                if (rows.isEmpty()) errorRes = R.string.screenshot_import_no_titles
                phase = ScreenshotPhase.Confirm
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                errorRes = R.string.screenshot_import_failed
                rows.clear()
                phase = ScreenshotPhase.Confirm
            }
        }
    }

    fun advance() {
        review = emptyList()
        rows.clear()
        if (queueIndex + 1 < queuePaths.size) {
            queueIndex++
            processCurrent()
        } else {
            queueIndex = queuePaths.size
            phase = ScreenshotPhase.Done
        }
    }

    /** Copies picked/shared images into the private cache queue. */
    fun enqueue(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val gen = ++generation
        phase = ScreenshotPhase.Preparing
        errorRes = null
        job = scope.launch {
            val copied = withContext(Dispatchers.IO) {
                uris.take(MAX_QUEUE_IMAGES).mapNotNull { uri ->
                    runCatching {
                        val target = File(cacheDir(), "${UUID.randomUUID()}.img")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    if (total > MAX_IMAGE_BYTES) {
                                        target.delete()
                                        return@runCatching null
                                    }
                                    output.write(buffer, 0, read)
                                }
                            }
                        } ?: return@runCatching null
                        target.absolutePath
                    }.getOrNull()
                }
            }
            if (gen != generation) {
                copied.forEach { runCatching { File(it).delete() } }
                return@launch
            }
            if (copied.isEmpty()) {
                phase = ScreenshotPhase.Pick
                errorRes = R.string.screenshot_import_failed
            } else {
                queuePaths = copied
                queueIndex = 0
                added = 0; skipped = 0; unmatched = emptyList()
                stopRequested = false
                processCurrent()
            }
        }
    }

    fun runReview() {
        val selected = rows.filter { it.checked }.map { it.title.trim() }
            .filter { it.isNotEmpty() }
        if (selected.isEmpty() || reviewBusy) return
        reviewBusy = true
        phase = ScreenshotPhase.Reviewing
        job = scope.launch {
            try {
                val entries = mutableListOf<ReviewEntry>()
                for (candidate in selected) {
                    val hits = vm.searchMetadata(candidate).getOrDefault(emptyList())
                    val ranked = ScreenshotTitles.rankCandidates(candidate, hits)
                    entries += ReviewEntry(
                        candidate = candidate,
                        hits = ranked,
                        picked = ranked.indexOfFirst { it.confident },
                    )
                }
                review = entries
            } catch (e: CancellationException) {
                throw e
            } finally {
                reviewBusy = false
            }
        }
    }

    fun addReviewedAndAdvance() {
        for (entry in review) {
            val hit = entry.hits.getOrNull(entry.picked)?.hit
            if (hit == null) {
                if (entry.hits.none { it.confident }) unmatched = unmatched + entry.candidate
            } else {
                addHit(hit, entry.candidate)
            }
        }
        advance()
    }

    /**
     * Adds every confident match in the current review plus the rest
     * of the queue without per-image review. Stops at image
     * boundaries; progress (queueIndex/added) is saveable.
     */
    fun addAllConfident() {
        if (job?.isActive == true && phase == ScreenshotPhase.AutoAdding) return
        phase = ScreenshotPhase.AutoAdding
        stopRequested = false
        job = scope.launch {
            try {
                // Current image: its reviewed confident picks, or a
                // fresh confident-only pass over the confirmed rows.
                if (review.isNotEmpty()) {
                    for (entry in review) {
                        val hit = entry.hits.firstOrNull { it.confident }?.hit
                        if (hit != null) addHit(hit, entry.candidate)
                        else unmatched = unmatched + entry.candidate
                    }
                    review = emptyList()
                    queueIndex++
                }
                while (queueIndex < queuePaths.size) {
                    if (stopRequested) break
                    val candidates = if (rows.isNotEmpty() && queueIndex == 0) {
                        rows.filter { it.checked }.map { it.title }
                    } else {
                        ocrCandidates(queuePaths[queueIndex])
                    }
                    rows.clear()
                    for (candidate in candidates) {
                        if (stopRequested) break
                        val hits = vm.searchMetadata(candidate).getOrDefault(emptyList())
                        val best = ScreenshotTitles.confidentMatch(candidate, hits)
                        if (best == null) unmatched = unmatched + candidate
                        else addHit(best, candidate)
                    }
                    queueIndex++
                }
                phase = ScreenshotPhase.Done
            } catch (e: CancellationException) {
                if (stopRequested) phase = ScreenshotPhase.Done else throw e
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_QUEUE_IMAGES)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty() && phase == ScreenshotPhase.Pick) enqueue(uris)
    }
    // System camera app: no CAMERA permission is requested or needed.
    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null && phase == ScreenshotPhase.Pick) {
            scope.launch {
                val path = withContext(Dispatchers.IO) {
                    runCatching {
                        val target = File(cacheDir(), "${UUID.randomUUID()}.jpg")
                        target.outputStream().use {
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)
                        }
                        target.absolutePath
                    }.getOrNull()
                }
                if (path != null) {
                    queuePaths = listOf(path)
                    queueIndex = 0
                    added = 0; skipped = 0; unmatched = emptyList()
                    processCurrent()
                }
            }
        }
    }

    // Shared images arrive once; copy them into the queue immediately
    // (the share grant is temporary), then tell the caller.
    LaunchedEffect(initialUris) {
        if (initialUris.isNotEmpty() && queuePaths.isEmpty()) {
            enqueue(initialUris)
            onInitialUrisConsumed()
        }
    }

    // Preview of the current image for tap-the-title-area re-reads.
    LaunchedEffect(queueIndex, queuePaths) {
        val path = queuePaths.getOrNull(queueIndex)
        preview = if (path == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                val sample = ScreenshotTitles.sampleSize(bounds.outWidth, bounds.outHeight, 720)
                BitmapFactory.decodeFile(
                    path, BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }.getOrNull()
        }
    }

    // Restore after rotation/process death: the queue + position are
    // saveable and the cache copies survive, so resume in place.
    LaunchedEffect(Unit) {
        when (phase) {
            ScreenshotPhase.Recognizing, ScreenshotPhase.Preparing -> {
                if (queuePaths.isNotEmpty() && queueIndex < queuePaths.size) {
                    processCurrent()
                } else {
                    phase = ScreenshotPhase.Pick
                }
            }
            ScreenshotPhase.Reviewing -> phase = ScreenshotPhase.Confirm
            ScreenshotPhase.AutoAdding -> addAllConfident()
            else -> Unit
        }
    }

    val inQueue = queuePaths.isNotEmpty() && queueIndex < queuePaths.size
    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = {
            if (phase != ScreenshotPhase.AutoAdding) dismiss()
        },
        containerColor = p.surface,
        title = {
            Text(
                stringResource(R.string.screenshot_import_title),
                color = p.text,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.screenshot_import_privacy),
                    color = p.muted,
                    fontSize = 12.sp,
                )
                if (inQueue && phase != ScreenshotPhase.Pick) {
                    ToolDeterminateProgress(
                        label = stringResource(
                            R.string.screenshot_import_queue_progress,
                            queueIndex + 1, queuePaths.size,
                        ),
                        done = queueIndex,
                        total = queuePaths.size,
                    )
                }
                errorRes?.let {
                    Text(stringResource(it), color = p.dangerForeground, fontSize = 12.sp)
                }
                when (phase) {
                    ScreenshotPhase.Pick -> {
                        // Big themed tile, not a bare text link: this is
                        // the entry Egi could not find in the sheet.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .themedSurface(RoundedCornerShape(16.dp), p.chip)
                                .clickable(role = Role.Button) {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                                .padding(16.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.ImageSearch,
                                    contentDescription = null,
                                    tint = p.primaryForeground,
                                    modifier = Modifier.size(28.dp),
                                )
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(
                                        stringResource(R.string.screenshot_import_pick),
                                        color = p.text,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                    )
                                    Text(
                                        stringResource(R.string.screenshot_import_pick_desc),
                                        color = p.muted,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { camera.launch(null) }) {
                            Icon(
                                Icons.Filled.PhotoCamera,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                stringResource(R.string.screenshot_import_camera),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    ScreenshotPhase.Preparing, ScreenshotPhase.Recognizing -> {
                        preview?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .themedSurface(RoundedCornerShape(12.dp), p.chip),
                            )
                        }
                        ToolIndeterminateProgress(
                            label = stringResource(
                                if (phase == ScreenshotPhase.Preparing) {
                                    R.string.screenshot_import_decoding
                                } else {
                                    R.string.screenshot_import_recognizing
                                }
                            )
                        )
                    }
                    ScreenshotPhase.Confirm -> {
                        preview?.let { bmp ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = stringResource(
                                        R.string.screenshot_import_tap_title_area
                                    ),
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .themedSurface(RoundedCornerShape(12.dp), p.chip)
                                        .pointerInput(queueIndex) {
                                            detectTapGestures { offset ->
                                                processCurrent(
                                                    focusX = offset.x / size.width,
                                                    focusY = offset.y / size.height,
                                                )
                                            }
                                        },
                                )
                                Text(
                                    stringResource(R.string.screenshot_import_tap_title_area),
                                    color = p.muted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.screenshot_import_confirm),
                            color = p.text,
                            fontSize = 13.sp,
                        )
                        rows.forEachIndexed { index, row ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = row.checked,
                                    onCheckedChange = { checked ->
                                        rows[index] = row.copy(checked = checked)
                                    },
                                )
                                OutlinedTextField(
                                    value = row.title,
                                    onValueChange = { rows[index] = row.copy(title = it) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    ScreenshotPhase.Reviewing -> {
                        if (reviewBusy) {
                            ToolIndeterminateProgress(
                                label = stringResource(R.string.screenshot_import_matching)
                            )
                        }
                        review.forEachIndexed { entryIndex, entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .themedSurface(RoundedCornerShape(14.dp), p.card)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    stringResource(
                                        R.string.screenshot_import_read_as, entry.candidate
                                    ),
                                    color = p.muted,
                                    fontSize = 11.sp,
                                )
                                if (entry.hits.isEmpty()) {
                                    Text(
                                        stringResource(R.string.screenshot_import_no_match),
                                        color = p.text,
                                        fontSize = 13.sp,
                                    )
                                }
                                entry.hits.forEachIndexed { hitIndex, scored ->
                                    val picked = entry.picked == hitIndex
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .themedSurface(
                                                RoundedCornerShape(10.dp),
                                                if (picked) p.primary else p.chip,
                                            )
                                            .clickable(role = Role.RadioButton) {
                                                review = review.toMutableList().also {
                                                    it[entryIndex] = entry.copy(
                                                        picked = if (picked) -1 else hitIndex
                                                    )
                                                }
                                            }
                                            .padding(8.dp),
                                    ) {
                                        if (scored.hit.posterUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = scored.hit.posterUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(width = 36.dp, height = 52.dp)
                                                    .themedSurface(
                                                        RoundedCornerShape(6.dp), p.chip
                                                    ),
                                            )
                                        }
                                        Column(
                                            Modifier
                                                .weight(1f)
                                                .padding(start = 10.dp)
                                        ) {
                                            Text(
                                                scored.hit.title,
                                                color = if (picked) p.onPrimary else p.text,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                            )
                                            Text(
                                                listOf(
                                                    scored.hit.source,
                                                    scored.hit.year,
                                                ).filter { it.isNotBlank() }
                                                    .joinToString(" · "),
                                                color = if (picked) p.onPrimary else p.muted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        if (scored.confident) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = stringResource(
                                                    R.string.screenshot_import_confident
                                                ),
                                                tint = if (picked) p.onPrimary
                                                    else p.primaryForeground,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Text(
                                            "${(scored.confidence * 100).toInt()}%",
                                            color = if (picked) p.onPrimary else p.text,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(start = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    ScreenshotPhase.AutoAdding -> {
                        ToolDeterminateProgress(
                            label = stringResource(R.string.screenshot_import_auto_adding),
                            done = queueIndex,
                            total = queuePaths.size,
                        )
                        if (added > 0 || skipped > 0) {
                            Text(summary, color = p.text, fontSize = 13.sp)
                        }
                    }
                    ScreenshotPhase.Done -> Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (stopRequested) {
                            Text(
                                stringResource(R.string.screenshot_import_stopped),
                                color = p.muted,
                                fontSize = 12.sp,
                            )
                        }
                        Text(summary, color = p.text, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            when (phase) {
                ScreenshotPhase.Confirm -> Row {
                    TextButton(
                        onClick = { addAllConfident() },
                        enabled = rows.any { it.checked && it.title.isNotBlank() },
                    ) { Text(stringResource(R.string.screenshot_import_add_all_confident)) }
                    TextButton(
                        onClick = { runReview() },
                        enabled = rows.any { it.checked && it.title.isNotBlank() },
                    ) { Text(stringResource(R.string.screenshot_import_review)) }
                }
                ScreenshotPhase.Reviewing -> Row {
                    TextButton(
                        onClick = { addAllConfident() },
                        enabled = !reviewBusy,
                    ) { Text(stringResource(R.string.screenshot_import_add_all_confident)) }
                    TextButton(
                        onClick = { addReviewedAndAdvance() },
                        enabled = !reviewBusy,
                    ) {
                        Text(
                            stringResource(
                                if (queueIndex + 1 < queuePaths.size) {
                                    R.string.screenshot_import_add_next
                                } else {
                                    R.string.screenshot_import_add
                                }
                            )
                        )
                    }
                }
                ScreenshotPhase.Done -> TextButton(onClick = { dismiss() }) {
                    Text(stringResource(R.string.close))
                }
                else -> Unit
            }
        },
        dismissButton = {
            when (phase) {
                ScreenshotPhase.AutoAdding -> TextButton(
                    onClick = {
                        stopRequested = true
                        job?.cancel()
                    },
                    enabled = !stopRequested,
                ) {
                    Text(
                        stringResource(
                            if (stopRequested) R.string.screenshot_import_stopping
                            else R.string.screenshot_import_stop
                        ),
                        color = p.dangerForeground,
                    )
                }
                ScreenshotPhase.Confirm, ScreenshotPhase.Reviewing -> Row {
                    if (queueIndex > 0 && phase == ScreenshotPhase.Confirm) {
                        TextButton(onClick = {
                            queueIndex--
                            processCurrent()
                        }) { Text(stringResource(R.string.screenshot_import_back)) }
                    }
                    if (phase == ScreenshotPhase.Reviewing) {
                        TextButton(onClick = { phase = ScreenshotPhase.Confirm }) {
                            Text(stringResource(R.string.screenshot_import_back))
                        }
                    }
                    TextButton(onClick = { advance() }) {
                        Text(stringResource(R.string.screenshot_import_skip_image))
                    }
                    TextButton(onClick = { dismiss() }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
                ScreenshotPhase.Done -> Unit
                else -> TextButton(onClick = { dismiss() }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
    )
}

/**
 * Decodes a queued cache copy bounds-sampled to at most ~2048px per
 * side, paired with its EXIF rotation for ML Kit. Crafted headers
 * with absurd dimensions are rejected before decoding.
 */
private fun decodeBoundedFile(file: File): Pair<Bitmap, Int>? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val rotationDegrees = runCatching {
        when (
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)
    val sample = ScreenshotTitles.sampleSize(bounds.outWidth, bounds.outHeight)
    val bitmap = BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: return null
    if (bitmap.width.toLong() * bitmap.height.toLong() > 4096L * 4096L) {
        bitmap.recycle()
        return null
    }
    return bitmap to rotationDegrees
}
