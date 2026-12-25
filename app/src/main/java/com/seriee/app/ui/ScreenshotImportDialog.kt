package com.seriee.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.ScreenshotTitles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private data class ScreenshotRow(val title: String, val checked: Boolean = true)

private enum class ScreenshotPhase { Pick, Decoding, Recognizing, Confirm, Matching, Done }

/** Rows as a flat [title, checked, title, checked, ...] string list. */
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

/**
 * Import titles from a screenshot of another app's list (issue #446).
 *
 * Privacy shape: the image is picked through the system photo picker
 * (no storage permission) or the system camera app (no camera
 * permission), decoded in memory, and OCR runs fully on-device with
 * the bundled ML Kit recognizer — the image never leaves the device
 * and is never written to disk. Only the candidate titles the user
 * confirms are sent to the usual metadata sources for matching.
 */
@Composable
fun ScreenshotImportDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // All dialog state is saveable: plain remember lost the confirmed
    // rows/edits (and any partial import summary) on rotation.
    var phase by rememberSaveable { mutableStateOf(ScreenshotPhase.Pick) }
    var errorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var rows by rememberSaveable(stateSaver = ScreenshotRowsSaver) {
        mutableStateOf(mutableStateListOf<ScreenshotRow>())
    }
    var summary by rememberSaveable { mutableStateOf("") }
    // Matching progress, persisted per candidate so a rotation mid-loop
    // resumes where it stopped instead of cancelling after partial adds
    // and dropping back to Pick with no summary. The dedupe sets are
    // rebuilt from the library on resume, so a title added just before
    // the interruption is recognised and not added twice.
    var matchQueue by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    var matchIndex by rememberSaveable { mutableStateOf(0) }
    var matchAdded by rememberSaveable { mutableStateOf(0) }
    var matchSkipped by rememberSaveable { mutableStateOf(0) }
    var matchUnmatched by rememberSaveable(stateSaver = ScreenshotStringListSaver) {
        mutableStateOf<List<String>>(emptyList())
    }
    // Stop pressed during Matching: saveable, so a rotation while the
    // stop is landing still finishes into the partial Done summary
    // instead of resuming the whole queue.
    var stopRequested by rememberSaveable { mutableStateOf(false) }
    var matchingJob by remember { mutableStateOf<Job?>(null) }
    // Generation of the latest picked/captured image. A decode or OCR
    // result that is not from the newest image is dropped, so two
    // images can never race and the slower one win.
    var imageGeneration by remember { mutableIntStateOf(0) }
    val addedLabel = stringResource(R.string.screenshot_import_added)
    val skippedLabel = stringResource(R.string.screenshot_import_skipped)
    val unmatchedLabel = stringResource(R.string.screenshot_import_unmatched)

    fun recognize(bitmap: Bitmap, rotationDegrees: Int = 0, generation: Int) {
        phase = ScreenshotPhase.Recognizing
        errorRes = null
        scope.launch {
            runCatching {
                val text = recognizeText(bitmap, rotationDegrees)
                ScreenshotTitles.extract(text.lines())
            }.onSuccess { candidates ->
                if (generation != imageGeneration) return@onSuccess
                rows.clear()
                rows.addAll(candidates.map { ScreenshotRow(it) })
                phase = ScreenshotPhase.Confirm
                if (candidates.isEmpty()) errorRes = R.string.screenshot_import_no_titles
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (generation != imageGeneration) return@onFailure
                phase = ScreenshotPhase.Pick
                errorRes = R.string.screenshot_import_failed
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        // The Pick buttons are gone while Decoding/Recognizing/Matching,
        // so a second pick cannot start; the phase + generation guards
        // also drop any stale picker result that still lands.
        if (uri != null && phase == ScreenshotPhase.Pick) {
            val generation = ++imageGeneration
            // Enter the busy phase BEFORE decoding: decode of a large
            // gallery image used to run with the Pick buttons still
            // live, inviting a second, racing image.
            phase = ScreenshotPhase.Decoding
            errorRes = null
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching { decodeBounded(context, uri) }.getOrNull()
                }
                if (generation != imageGeneration) return@launch
                if (decoded == null) {
                    phase = ScreenshotPhase.Pick
                    errorRes = R.string.screenshot_import_failed
                } else {
                    recognize(decoded.first, decoded.second, generation)
                }
            }
        }
    }
    // System camera app: no CAMERA permission is requested or needed.
    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null && phase == ScreenshotPhase.Pick) {
            recognize(bitmap, generation = ++imageGeneration)
        }
    }

    fun updateSummary() {
        summary = buildString {
            append("$addedLabel: $matchAdded")
            if (matchSkipped > 0) append("\n$skippedLabel: $matchSkipped")
            if (matchUnmatched.isNotEmpty()) {
                append("\n$unmatchedLabel: ${matchUnmatched.joinToString(", ")}")
            }
        }
    }

    fun runMatching() {
        if (matchingJob?.isActive == true) return
        phase = ScreenshotPhase.Matching
        matchingJob = scope.launch {
            // Mutable copies: every title added by THIS import joins the
            // dedupe sets, so the same title appearing twice in one
            // screenshot (or matching the same metadata entry twice) is
            // not added twice.
            val existingKeys = vm.items.map { it.source to it.sourceId }.toMutableSet()
            val existingTitles = vm.items
                .map { ScreenshotTitles.normalize(it.title) }.toMutableSet()
            try {
                while (matchIndex < matchQueue.size) {
                    // Stop lands at a candidate boundary: the title in
                    // flight either completes (and is counted) or its
                    // search is cancelled below — never half-added.
                    if (stopRequested) break
                    val candidate = matchQueue[matchIndex]
                    val normalized = ScreenshotTitles.normalize(candidate)
                    if (normalized in existingTitles) {
                        matchSkipped++
                    } else {
                        val hits = vm.searchMetadata(candidate).getOrDefault(emptyList())
                        // Same work from two sources corroborates
                        // instead of cancelling the margin (exact
                        // AniList + TMDB hits used to be unmatched).
                        val best = ScreenshotTitles.confidentMatch(candidate, hits)
                        when {
                            best == null ->
                                matchUnmatched = matchUnmatched + candidate
                            (best.source to best.sourceId) in existingKeys -> matchSkipped++
                            else -> {
                                vm.addFromMetadata(best)
                                existingKeys += best.source to best.sourceId
                                existingTitles += ScreenshotTitles.normalize(best.title)
                                existingTitles += normalized
                                matchAdded++
                            }
                        }
                    }
                    matchIndex++
                    // Surface partial progress as we go: if the process
                    // dies here, the restored summary still reports what
                    // was already added.
                    updateSummary()
                }
                updateSummary()
                phase = ScreenshotPhase.Done
            } catch (e: CancellationException) {
                updateSummary()
                if (stopRequested) {
                    // User pressed Stop: the in-flight search was
                    // cancelled, everything already added stays, and
                    // the partial summary is the result.
                    phase = ScreenshotPhase.Done
                } else {
                    // Rotation/dispose: progress above is saveable and
                    // the restore effect resumes the loop; never
                    // swallow this.
                    throw e
                }
            } finally {
                matchingJob = null
            }
        }
    }

    fun matchAndAdd() {
        val selected = rows.filter { it.checked }.map { it.title.trim() }
            .filter { it.isNotEmpty() }
        if (selected.isEmpty()) return
        matchQueue = selected
        matchIndex = 0
        matchAdded = 0
        matchSkipped = 0
        matchUnmatched = emptyList()
        summary = ""
        stopRequested = false
        runMatching()
    }

    // Restore after rotation/process death. Matching resumes from the
    // persisted progress; Recognizing cannot resume (the bitmap is gone
    // with the old composition), so it falls back to Pick with an error
    // instead of stranding on a spinner.
    LaunchedEffect(Unit) {
        when (phase) {
            ScreenshotPhase.Matching -> runMatching()
            // Decoding likewise cannot resume: the picked URI result
            // was consumed by the old composition.
            ScreenshotPhase.Decoding, ScreenshotPhase.Recognizing -> {
                phase = ScreenshotPhase.Pick
                errorRes = R.string.screenshot_import_failed
            }
            else -> Unit
        }
    }

    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = { if (phase != ScreenshotPhase.Matching) onDismiss() },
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
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.screenshot_import_privacy),
                    color = p.muted,
                    fontSize = 12.sp,
                )
                errorRes?.let {
                    Text(stringResource(it), color = p.dangerForeground, fontSize = 12.sp)
                }
                when (phase) {
                    ScreenshotPhase.Pick -> {
                        TextButton(onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        }) { Text(stringResource(R.string.screenshot_import_pick)) }
                        TextButton(onClick = { camera.launch(null) }) {
                            Text(stringResource(R.string.screenshot_import_camera))
                        }
                    }
                    ScreenshotPhase.Decoding, ScreenshotPhase.Recognizing -> {
                        ToolIndeterminateProgress(
                            label = stringResource(
                                if (phase == ScreenshotPhase.Decoding) {
                                    R.string.screenshot_import_decoding
                                } else {
                                    R.string.screenshot_import_recognizing
                                }
                            )
                        )
                    }
                    ScreenshotPhase.Matching -> {
                        // Determinate x/N over the confirmed queue, the
                        // title currently being searched, and the
                        // running partial summary.
                        ToolDeterminateProgress(
                            label = stringResource(R.string.screenshot_import_matching),
                            done = matchIndex,
                            total = matchQueue.size,
                        )
                        matchQueue.getOrNull(matchIndex)?.let { current ->
                            Text(
                                stringResource(
                                    R.string.screenshot_import_matching_title, current
                                ),
                                color = p.muted,
                                fontSize = 12.sp,
                            )
                        }
                        if (summary.isNotBlank()) {
                            Text(summary, color = p.text, fontSize = 13.sp)
                        }
                    }
                    ScreenshotPhase.Confirm -> {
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
                ScreenshotPhase.Confirm -> TextButton(
                    onClick = { matchAndAdd() },
                    enabled = rows.any { it.checked && it.title.isNotBlank() },
                ) { Text(stringResource(R.string.screenshot_import_add)) }
                ScreenshotPhase.Done -> TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.close))
                }
                else -> Unit
            }
        },
        dismissButton = {
            when (phase) {
                // Matching cannot be dismissed away (adds are already
                // landing), but Stop ends it at the next candidate
                // boundary with the partial summary.
                ScreenshotPhase.Matching -> TextButton(
                    onClick = {
                        stopRequested = true
                        matchingJob?.cancel()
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
                ScreenshotPhase.Done -> Unit
                else -> TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
    )
}

/** Bundled ML Kit recognizer: offline, no Play services download. */
private suspend fun recognizeText(bitmap: Bitmap, rotationDegrees: Int = 0): String =
    suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        // Hunt4 H: cancellation can race the ML Kit callbacks; close
        // exactly once whichever path wins.
        val closed = java.util.concurrent.atomic.AtomicBoolean(false)
        fun closeOnce() {
            if (closed.compareAndSet(false, true)) recognizer.close()
        }
        recognizer.process(InputImage.fromBitmap(bitmap, rotationDegrees))
            .addOnSuccessListener { result ->
                closeOnce()
                if (cont.isActive) cont.resume(result.text)
            }
            .addOnFailureListener { e ->
                closeOnce()
                if (cont.isActive) cont.resumeWithException(e)
            }
        cont.invokeOnCancellation { closeOnce() }
    }

/**
 * Decodes a picked image bounds-sampled to at most ~2048px per side,
 * paired with its EXIF rotation (degrees) for ML Kit. Picked JPEG photos
 * are stored sideways with an orientation tag (screenshots/PNGs are 0);
 * feeding the raw bitmap at rotation 0 made OCR find no titles.
 */
private fun decodeBounded(
    context: android.content.Context,
    uri: Uri
): Pair<Bitmap, Int>? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    } ?: return null
    // Corrupt/crafted headers report non-positive or absurd sizes;
    // never feed those into the sampling loop or the decoder.
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { input ->
        runCatching {
            when (
                ExifInterface(input).getAttributeInt(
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
    } ?: 0
    // Overflow-safe sampling (Long math, hard cap): extreme header
    // dimensions must not wrap the sample size negative.
    val sample = ScreenshotTitles.sampleSize(bounds.outWidth, bounds.outHeight)
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    // A decoder that ignored the sample size must not hand ML Kit a
    // multi-hundred-megapixel bitmap.
    if (bitmap.width.toLong() * bitmap.height.toLong() > 4096L * 4096L) {
        bitmap.recycle()
        return null
    }
    return bitmap to rotationDegrees
}
