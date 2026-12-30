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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
    // Images dropped by the queue cap / size limit / unreadable
    // files, reported in the summary instead of silently lost (M3).
    var droppedImages by rememberSaveable { mutableIntStateOf(0) }
    // Source URIs of an in-flight copy, so a rotation/process death
    // during Preparing can resume the copy instead of losing the
    // batch and leaking partial cache files (M1).
    var pendingSourceUris by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    // A second share arriving while a copy is in flight waits here
    // and is appended when the first copy lands (H4).
    var pendingAppendUris by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    // Which queue image [rows] belong to (-1 = none), so Add-all
    // honours the edited/confirmed rows for every image (H3).
    var rowsForIndex by rememberSaveable { mutableIntStateOf(-1) }
    // Per-image counter snapshots ("index|added|skipped|unmatched")
    // so Back-and-redo rolls the summary back instead of
    // double-counting (M2).
    var counterSnapshots by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    // "index|normalized candidate" keys already counted by auto-add
    // or review, so a restore/resume never recounts them (M1).
    var countedCandidates by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    // Review entries hold MetadataResults; not saveable, so a restore
    // mid-review falls back to Confirm with the rows intact.
    var review by remember { mutableStateOf<List<ReviewEntry>>(emptyList()) }
    // Queue index [review] was built for; a stale review finishing
    // after Skip/Back must never be applied to another image (H2).
    var reviewForIndex by remember { mutableIntStateOf(-1) }
    var reviewBusy by remember { mutableStateOf(false) }
    // Re-entry guard for queue navigation (double-tap Add/Skip/Back).
    var navigating by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var generation by remember { mutableIntStateOf(0) }

    val addedLabel = stringResource(R.string.screenshot_import_added)
    val skippedLabel = stringResource(R.string.screenshot_import_skipped)
    val unmatchedLabel = stringResource(R.string.screenshot_import_unmatched)
    val moreLabel = stringResource(R.string.screenshot_import_more_unmatched)
    val droppedLabel = stringResource(R.string.screenshot_import_dropped)
    val summary = buildString {
        append("$addedLabel: $added")
        if (skipped > 0) append("\n$skippedLabel: $skipped")
        if (unmatched.isNotEmpty()) {
            // Bounded: a big batch must not dump every title (LOW).
            val shown = unmatched.take(10).joinToString(", ")
            append("\n$unmatchedLabel: $shown")
            if (unmatched.size > 10) {
                append(" " + String.format(moreLabel, unmatched.size - 10))
            }
        }
        if (droppedImages > 0) {
            append("\n" + String.format(droppedLabel, droppedImages))
        }
    }

    fun cacheDir(): File = File(context.cacheDir, "ocr-queue").apply { mkdirs() }

    fun cleanupQueue() {
        queuePaths.forEach { runCatching { File(it).delete() } }
    }

    fun dismiss() {
        generation++
        job?.cancel()
        cleanupQueue()
        onDismiss()
    }

    /** Snapshot counters before image [index] is counted (M2). */
    fun snapshotCounters(index: Int) {
        if (counterSnapshots.any { it.substringBefore('|').toIntOrNull() == index }) return
        counterSnapshots = counterSnapshots +
            "$index|$added|$skipped|${unmatched.size}"
    }

    /** Roll counters back to the snapshot taken before [index]. */
    fun rollbackCounters(index: Int) {
        val snap = counterSnapshots
            .firstOrNull { it.substringBefore('|').toIntOrNull() == index } ?: return
        val parts = snap.split('|').mapNotNull { it.toIntOrNull() }
        if (parts.size == 4) {
            added = parts[1]; skipped = parts[2]
            unmatched = unmatched.take(parts[3])
        }
        counterSnapshots = counterSnapshots.filter {
            (it.substringBefore('|').toIntOrNull() ?: -1) < index
        }
        countedCandidates = countedCandidates.filter {
            (it.substringBefore('|').toIntOrNull() ?: -1) < index
        }
    }

    fun candidateKey(index: Int, candidate: String) =
        "$index|${ScreenshotTitles.normalize(candidate)}"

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
        try {
            val lines = withContext(Dispatchers.Default) {
                ScreenshotOcr.recognizeLines(decoded.first, decoded.second, focusX, focusY)
            }
            return ScreenshotTitles.extract(lines)
        } finally {
            // ML Kit reads only the pipeline's own variants, never
            // this source bitmap, so recycling on cancel is safe.
            if (!decoded.first.isRecycled) decoded.first.recycle()
        }
    }

    fun processCurrent(focusX: Float? = null, focusY: Float? = null) {
        val path = queuePaths.getOrNull(queueIndex) ?: run {
            phase = ScreenshotPhase.Done
            return
        }
        val gen = ++generation
        val indexAtStart = queueIndex
        snapshotCounters(indexAtStart)
        phase = ScreenshotPhase.Recognizing
        errorRes = null
        job = scope.launch {
            try {
                val candidates = ocrCandidates(path, focusX, focusY)
                if (gen != generation || indexAtStart != queueIndex) return@launch
                rowsForIndex = indexAtStart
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
                navigating = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation || indexAtStart != queueIndex) return@launch
                errorRes = R.string.screenshot_import_failed
                rows.clear()
                rowsForIndex = indexAtStart
                phase = ScreenshotPhase.Confirm
                navigating = false
            }
        }
    }

    fun advance() {
        // Held until the next image reaches Confirm/Done, so a
        // double-tap in the same frame cannot skip an image (M2).
        if (navigating) return
        navigating = true
        advanceLocked()
    }

    fun advanceLocked() {
        generation++
        review = emptyList()
        reviewForIndex = -1
        reviewBusy = false
        rows.clear()
        rowsForIndex = -1
        if (queueIndex + 1 < queuePaths.size) {
            queueIndex++
            processCurrent()
        } else {
            queueIndex = queuePaths.size
            phase = ScreenshotPhase.Done
            navigating = false
        }
    }

    /**
     * Copies picked/shared images into the private cache queue.
     * With [append] the batch joins the existing queue (a second
     * share while the dialog is open, hunt9 H4) instead of replacing
     * or being lost; images over the cap / size limit / unreadable
     * are counted in [droppedImages] and reported (M3). Cancelling
     * mid-copy deletes every partial copy (M1).
     */
    fun enqueue(uris: List<Uri>, append: Boolean = false) {
        if (uris.isEmpty()) return
        if (phase == ScreenshotPhase.Preparing && !append) {
            // A copy is already in flight; queue behind it (H4).
            pendingAppendUris = pendingAppendUris + uris.map { it.toString() }
            return
        }
        val gen = ++generation
        val phaseBefore = phase
        val wasDone = phaseBefore == ScreenshotPhase.Done
        val previousSize = queuePaths.size
        if (!append) {
            droppedImages = 0
            pendingSourceUris = uris.map { it.toString() }
        }
        phase = ScreenshotPhase.Preparing
        errorRes = null
        job = scope.launch {
            val copiedSoFar = java.util.Collections.synchronizedList(mutableListOf<String>())
            try {
                val room = (MAX_QUEUE_IMAGES - if (append) previousSize else 0)
                    .coerceAtLeast(0)
                val accepted = uris.take(room)
                var dropped = uris.size - accepted.size
                val copied = withContext(Dispatchers.IO) {
                    accepted.mapNotNull { uri ->
                        val target = File(cacheDir(), "${UUID.randomUUID()}.img")
                        try {
                            val input = context.contentResolver.openInputStream(uri)
                            if (input == null) {
                                dropped++
                                return@mapNotNull null
                            }
                            input.use { stream ->
                                target.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    var total = 0L
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = stream.read(buffer)
                                        if (read < 0) break
                                        total += read
                                        if (total > MAX_IMAGE_BYTES) {
                                            target.delete()
                                            dropped++
                                            return@mapNotNull null
                                        }
                                        output.write(buffer, 0, read)
                                    }
                                }
                            }
                            copiedSoFar += target.absolutePath
                            target.absolutePath
                        } catch (e: CancellationException) {
                            target.delete()
                            throw e
                        } catch (e: Exception) {
                            target.delete()
                            dropped++
                            null
                        }
                    }
                }
                if (gen != generation) {
                    copied.forEach { runCatching { File(it).delete() } }
                    return@launch
                }
                droppedImages += dropped
                if (!append) pendingSourceUris = emptyList()
                if (copied.isEmpty()) {
                    phase = when {
                        append && wasDone -> ScreenshotPhase.Done
                        append && phaseBefore == ScreenshotPhase.AutoAdding ->
                            ScreenshotPhase.AutoAdding
                        append && phaseBefore == ScreenshotPhase.Reviewing ->
                            ScreenshotPhase.Reviewing
                        append -> ScreenshotPhase.Confirm
                        else -> ScreenshotPhase.Pick
                    }
                    if (!append) errorRes = R.string.screenshot_import_failed
                } else if (append) {
                    queuePaths = queuePaths + copied
                    if (wasDone) {
                        // Resume at the first appended image; the
                        // summary keeps counting cumulatively.
                        stopRequested = false
                        queueIndex = previousSize
                        processCurrent()
                    } else when (phaseBefore) {
                        ScreenshotPhase.Recognizing, ScreenshotPhase.Pick ->
                            processCurrent()
                        ScreenshotPhase.AutoAdding ->
                            phase = ScreenshotPhase.AutoAdding
                        ScreenshotPhase.Reviewing ->
                            phase = ScreenshotPhase.Reviewing
                        else -> {
                            phase = ScreenshotPhase.Confirm
                            navigating = false
                        }
                    }
                } else {
                    queuePaths = copied
                    queueIndex = 0
                    added = 0; skipped = 0; unmatched = emptyList()
                    counterSnapshots = emptyList()
                    countedCandidates = emptyList()
                    stopRequested = false
                    processCurrent()
                }
                if (pendingAppendUris.isNotEmpty()) {
                    val pending = pendingAppendUris.map { Uri.parse(it) }
                    pendingAppendUris = emptyList()
                    enqueue(pending, append = true)
                }
            } catch (e: CancellationException) {
                copiedSoFar.forEach { runCatching { File(it).delete() } }
                throw e
            }
        }
    }

    fun runReview() {
        val selected = rows.filter { it.checked }.map { it.title.trim() }
            .filter { it.isNotEmpty() }
        if (selected.isEmpty() || reviewBusy || navigating) return
        val gen = ++generation
        val indexAtStart = queueIndex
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
                // Skip/Back during review bumps the generation and
                // moves the index: never land a stale review on the
                // next image (hunt9 H2).
                if (gen == generation && indexAtStart == queueIndex) {
                    review = entries
                    reviewForIndex = indexAtStart
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (gen == generation) reviewBusy = false
            }
        }
    }

    fun addReviewedAndAdvance() {
        if (navigating || reviewBusy) return
        if (reviewForIndex == queueIndex) {
            snapshotCounters(queueIndex)
            for (entry in review) {
                val key = candidateKey(queueIndex, entry.candidate)
                if (key in countedCandidates) continue
                countedCandidates = countedCandidates + key
                val hit = entry.hits.getOrNull(entry.picked)?.hit
                if (hit == null) {
                    if (entry.hits.none { it.confident }) {
                        unmatched = unmatched + entry.candidate
                    }
                } else {
                    addHit(hit, entry.candidate)
                }
            }
        }
        advance()
    }

    /**
     * Adds every confident match in the current review plus the rest
     * of the queue without per-image review. Stops at image
     * boundaries; progress (queueIndex/added) is saveable. With
     * [resume] (restore after rotation/process death) a Stop the
     * user already tapped is honoured instead of resetting it, and
     * already-counted candidates are not counted again (M1).
     */
    fun addAllConfident(resume: Boolean = false) {
        if (job?.isActive == true && phase == ScreenshotPhase.AutoAdding) return
        if (resume && stopRequested) {
            phase = ScreenshotPhase.Done
            return
        }
        if (!resume) stopRequested = false
        val gen = ++generation
        phase = ScreenshotPhase.AutoAdding
        job = scope.launch {
            try {
                // Current image: its reviewed confident picks first.
                if (review.isNotEmpty() && reviewForIndex == queueIndex) {
                    snapshotCounters(queueIndex)
                    for (entry in review) {
                        val key = candidateKey(queueIndex, entry.candidate)
                        if (key in countedCandidates) continue
                        countedCandidates = countedCandidates + key
                        val hit = entry.hits.firstOrNull { it.confident }?.hit
                        if (hit != null) addHit(hit, entry.candidate)
                        else unmatched = unmatched + entry.candidate
                    }
                    review = emptyList()
                    reviewForIndex = -1
                    rows.clear()
                    rowsForIndex = -1
                    queueIndex++
                }
                while (queueIndex < queuePaths.size) {
                    if (stopRequested || gen != generation) break
                    snapshotCounters(queueIndex)
                    // Edited/confirmed rows win for the current image
                    // at ANY queue position (hunt9 H3); only images
                    // the user never confirmed are re-OCR'd raw.
                    val candidates = if (rowsForIndex == queueIndex) {
                        rows.filter { it.checked }.map { it.title.trim() }
                            .filter { it.isNotEmpty() }
                    } else {
                        ocrCandidates(queuePaths[queueIndex])
                    }
                    rows.clear()
                    rowsForIndex = -1
                    for (candidate in candidates) {
                        if (stopRequested || gen != generation) break
                        val key = candidateKey(queueIndex, candidate)
                        if (key in countedCandidates) continue
                        countedCandidates = countedCandidates + key
                        val hits = vm.searchMetadata(candidate).getOrDefault(emptyList())
                        val best = ScreenshotTitles.confidentMatch(candidate, hits)
                        if (best == null) unmatched = unmatched + candidate
                        else addHit(best, candidate)
                    }
                    if (stopRequested || gen != generation) break
                    queueIndex++
                }
                if (gen == generation) phase = ScreenshotPhase.Done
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
            val gen = ++generation
            phase = ScreenshotPhase.Preparing
            job = scope.launch {
                var writtenPath: String? = null
                try {
                    val path = withContext(Dispatchers.IO) {
                        runCatching {
                            val target = File(cacheDir(), "${UUID.randomUUID()}.jpg")
                            try {
                                target.outputStream().use {
                                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)
                                }
                            } catch (e: Exception) {
                                target.delete()
                                throw e
                            }
                            writtenPath = target.absolutePath
                            target.absolutePath
                        }.getOrNull()
                    }
                    if (gen != generation) {
                        path?.let { runCatching { File(it).delete() } }
                        return@launch
                    }
                    if (path != null) {
                        queuePaths = listOf(path)
                        queueIndex = 0
                        added = 0; skipped = 0; unmatched = emptyList()
                        counterSnapshots = emptyList()
                        countedCandidates = emptyList()
                        droppedImages = 0
                        processCurrent()
                    } else {
                        phase = ScreenshotPhase.Pick
                        errorRes = R.string.screenshot_import_failed
                    }
                } catch (e: CancellationException) {
                    // Dismissed mid-write: no orphan cache copy (M1).
                    writtenPath?.let { runCatching { File(it).delete() } }
                    throw e
                }
            }
        }
    }

    // Shared images: copy into the queue immediately (the share
    // grant is temporary), then tell the caller. A second share
    // while a batch is open APPENDS to the queue instead of being
    // silently lost (hunt9 H4).
    LaunchedEffect(initialUris) {
        if (initialUris.isNotEmpty()) {
            val append = queuePaths.isNotEmpty() ||
                phase != ScreenshotPhase.Pick
            enqueue(initialUris, append = append)
            onInitialUrisConsumed()
        }
    }

    // Preview of the current image for tap-the-title-area re-reads.
    // Generation-checked so a slow decode of the previous image can
    // never overwrite the current preview (M4); replaced bitmaps
    // are recycled after the next frame.
    var previewGeneration by remember { mutableIntStateOf(0) }
    LaunchedEffect(queueIndex, queuePaths) {
        val gen = ++previewGeneration
        val path = queuePaths.getOrNull(queueIndex)
        val decoded = if (path == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                val sample = ScreenshotTitles.sampleSize(bounds.outWidth, bounds.outHeight, 720)
                BitmapFactory.decodeFile(
                    path, BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }.getOrNull()
        }
        if (gen != previewGeneration) {
            decoded?.let { if (!it.isRecycled) it.recycle() }
            return@LaunchedEffect
        }
        val old = preview
        preview = decoded
        if (old != null && old !== decoded) {
            withFrameNanos { }
            if (!old.isRecycled) old.recycle()
        }
    }
    val latestPreview by rememberUpdatedState(preview)
    DisposableEffect(Unit) {
        onDispose {
            latestPreview?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    // Restore after rotation/process death: the queue + position are
    // saveable and the cache copies survive, so resume in place.
    LaunchedEffect(Unit) {
        when (phase) {
            ScreenshotPhase.Preparing -> {
                when {
                    queuePaths.isNotEmpty() && queueIndex < queuePaths.size ->
                        processCurrent()
                    pendingSourceUris.isNotEmpty() -> {
                        // Copy was in flight when we died: resume it
                        // from the saved source URIs (M1). Partial
                        // cache files from the dead copy are swept.
                        val sources = pendingSourceUris.map { Uri.parse(it) }
                        pendingSourceUris = emptyList()
                        withContext(Dispatchers.IO) {
                            cacheDir().listFiles()?.forEach { file ->
                                if (file.absolutePath !in queuePaths) file.delete()
                            }
                        }
                        phase = ScreenshotPhase.Pick
                        enqueue(sources)
                    }
                    else -> {
                        withContext(Dispatchers.IO) {
                            cacheDir().listFiles()?.forEach { file ->
                                if (file.absolutePath !in queuePaths) file.delete()
                            }
                        }
                        phase = ScreenshotPhase.Pick
                    }
                }
            }
            ScreenshotPhase.Recognizing -> {
                if (queuePaths.isNotEmpty() && queueIndex < queuePaths.size) {
                    processCurrent()
                } else {
                    phase = ScreenshotPhase.Pick
                }
            }
            ScreenshotPhase.Reviewing -> phase = ScreenshotPhase.Confirm
            ScreenshotPhase.AutoAdding -> addAllConfident(resume = true)
            ScreenshotPhase.Pick -> {
                // Sweep orphaned cache copies from a batch whose
                // dialog was removed without dismiss (M1 privacy).
                if (queuePaths.isEmpty()) {
                    withContext(Dispatchers.IO) {
                        cacheDir().listFiles()?.forEach { it.delete() }
                    }
                }
            }
            else -> Unit
        }
        if (pendingAppendUris.isNotEmpty() &&
            phase != ScreenshotPhase.Preparing
        ) {
            val pending = pendingAppendUris.map { Uri.parse(it) }
            pendingAppendUris = emptyList()
            enqueue(pending, append = true)
        }
    }

    val inQueue = queuePaths.isNotEmpty() && queueIndex < queuePaths.size
    // Themed button colours/shape incl. a real disabled dim (M15).
    val ocrButtonColors = ButtonDefaults.textButtonColors(
        contentColor = p.primaryForeground,
        disabledContentColor = p.muted.copy(alpha = 0.45f),
    )
    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = {
            if (phase != ScreenshotPhase.AutoAdding) dismiss()
        },
        containerColor = p.popupContainerColor(),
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
                        // Label already says "Image 1 of 5" (LOW).
                        showCount = false,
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
                        TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), onClick = { camera.launch(null) }) {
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
                                contentScale = ContentScale.Fit,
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
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .themedSurface(RoundedCornerShape(12.dp), p.chip)
                                        .pointerInput(queueIndex, bmp.width, bmp.height) {
                                            detectTapGestures { offset ->
                                                // Map through the Fit
                                                // letterbox, not the raw
                                                // container (M4).
                                                val fraction = ocrTapFraction(
                                                    size.width, size.height,
                                                    bmp.width, bmp.height,
                                                    offset.x, offset.y,
                                                ) ?: return@detectTapGestures
                                                processCurrent(
                                                    focusX = fraction.first,
                                                    focusY = fraction.second,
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
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = p.primary,
                                        checkmarkColor = p.onPrimary,
                                        uncheckedColor = p.muted,
                                    ),
                                )
                                OutlinedTextField(
                                    value = row.title,
                                    onValueChange = { rows[index] = row.copy(title = it) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = p.primaryForeground,
                                        unfocusedBorderColor = p.border,
                                        focusedTextColor = p.text,
                                        unfocusedTextColor = p.text,
                                        cursorColor = p.primaryForeground,
                                    ),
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
                    TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), 
                        onClick = { addAllConfident() },
                        enabled = !navigating &&
                            rows.any { it.checked && it.title.isNotBlank() },
                    ) { Text(stringResource(R.string.screenshot_import_add_all_confident)) }
                    TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), 
                        onClick = { runReview() },
                        enabled = !navigating &&
                            rows.any { it.checked && it.title.isNotBlank() },
                    ) { Text(stringResource(R.string.screenshot_import_review)) }
                }
                ScreenshotPhase.Reviewing -> Row {
                    TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), 
                        onClick = { addAllConfident() },
                        enabled = !reviewBusy && !navigating,
                    ) { Text(stringResource(R.string.screenshot_import_add_all_confident)) }
                    TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), 
                        onClick = { addReviewedAndAdvance() },
                        enabled = !reviewBusy && !navigating,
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
                ScreenshotPhase.Done -> TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), onClick = { dismiss() }) {
                    Text(stringResource(R.string.close))
                }
                else -> Unit
            }
        },
        dismissButton = {
            when (phase) {
                ScreenshotPhase.AutoAdding -> TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), 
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
                        color = if (stopRequested) {
                            p.muted.copy(alpha = 0.45f)
                        } else {
                            p.dangerForeground
                        },
                    )
                }
                ScreenshotPhase.Confirm, ScreenshotPhase.Reviewing -> Row {
                    if (queueIndex > 0 && phase == ScreenshotPhase.Confirm) {
                        TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), 
                            onClick = {
                                if (!navigating) {
                                    navigating = true
                                    queueIndex--
                                    // Redoing this image must not
                                    // double-count it (M2).
                                    rollbackCounters(queueIndex)
                                    review = emptyList()
                                    reviewForIndex = -1
                                    processCurrent()
                                }
                            },
                            enabled = !navigating,
                        ) { Text(stringResource(R.string.screenshot_import_back)) }
                    }
                    if (phase == ScreenshotPhase.Reviewing) {
                        TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), onClick = {
                            generation++
                            reviewBusy = false
                            phase = ScreenshotPhase.Confirm
                        }) {
                            Text(stringResource(R.string.screenshot_import_back))
                        }
                    }
                    TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), 
                        onClick = { advance() },
                        enabled = !navigating,
                    ) {
                        Text(stringResource(R.string.screenshot_import_skip_image))
                    }
                    TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), onClick = { dismiss() }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
                ScreenshotPhase.Done -> Unit
                else -> TextButton(colors = ocrButtonColors, shape = RoundedCornerShape(12.dp), onClick = { dismiss() }) {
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

/**
 * Maps a tap inside a ContentScale.Fit preview container to image
 * fractions, accounting for the letterbox; null when the tap lands
 * in the letterbox bars (hunt9 M4).
 */
internal fun ocrTapFraction(
    containerWidth: Int,
    containerHeight: Int,
    imageWidth: Int,
    imageHeight: Int,
    tapX: Float,
    tapY: Float,
): Pair<Float, Float>? {
    if (containerWidth <= 0 || containerHeight <= 0 ||
        imageWidth <= 0 || imageHeight <= 0
    ) return null
    val scale = minOf(
        containerWidth.toFloat() / imageWidth,
        containerHeight.toFloat() / imageHeight,
    )
    val shownWidth = imageWidth * scale
    val shownHeight = imageHeight * scale
    val left = (containerWidth - shownWidth) / 2f
    val top = (containerHeight - shownHeight) / 2f
    val x = (tapX - left) / shownWidth
    val y = (tapY - top) / shownHeight
    if (x !in 0f..1f || y !in 0f..1f) return null
    return x to y
}
