package com.seriee.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.EpisodeFolderMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Saveable scan result as a flat string list: a header
 * [proposalCount, unmatchedCount], then 10 fields per proposal and 4 per
 * unmatched file. Results over [MAX_SAVED_RESULT_ROWS] rows are not
 * persisted (empty list): stuffing thousands of paths into the saved
 * instance state risks TransactionTooLargeException, and a rescan is
 * one tap from the restored folder URI.
 */
internal const val EPISODE_SCAN_SAVER_VERSION = "v2"

/**
 * Versioned flat encoding (hunt8 C10): a version header plus exact
 * length validation, so saved state written by an older format
 * (e.g. 9-field proposals across an app update) is discarded for a
 * rescan instead of restoring misaligned proposals.
 */
internal fun encodeEpisodeScanResult(
    result: EpisodeFolderMatcher.Result?,
): List<String> {
    if (result == null ||
        result.proposals.size + result.unmatched.size > MAX_SAVED_RESULT_ROWS
    ) {
        return emptyList()
    }
    return buildList {
        add(EPISODE_SCAN_SAVER_VERSION)
        add(result.proposals.size.toString())
        add(result.unmatched.size.toString())
        result.proposals.forEach { proposal ->
            add(proposal.itemId)
            add(proposal.itemTitle)
            add(proposal.season.toString())
            add(proposal.episode.toString())
            add(proposal.file.uri)
            add(proposal.file.displayName)
            add(proposal.file.relativePath)
            add(proposal.score.toString())
            add(proposal.state.name)
            add(proposal.existingUri.orEmpty())
        }
        result.unmatched.forEach { unmatched ->
            add(unmatched.file.uri)
            add(unmatched.file.displayName)
            add(unmatched.file.relativePath)
            add(unmatched.reason.name)
        }
    }
}

internal fun decodeEpisodeScanResult(
    saved: List<String>,
): EpisodeFolderMatcher.Result? {
    if (saved.size < 3 || saved[0] != EPISODE_SCAN_SAVER_VERSION) return null
    return runCatching {
        var index = 1
        fun next(): String = saved[index++]
        val proposalCount = next().toInt()
        val unmatchedCount = next().toInt()
        require(proposalCount in 0..MAX_SAVED_RESULT_ROWS)
        require(unmatchedCount in 0..MAX_SAVED_RESULT_ROWS)
        require(saved.size == 3 + proposalCount * 10 + unmatchedCount * 4)
        val proposals = List(proposalCount) {
            EpisodeFolderMatcher.Proposal(
                itemId = next(),
                itemTitle = next(),
                season = next().toInt(),
                episode = next().toInt(),
                file = EpisodeFolderMatcher.ScannedEpisodeFile(
                    uri = next(),
                    displayName = next(),
                    relativePath = next(),
                ),
                score = next().toDouble(),
                state = EpisodeFolderMatcher.ProposalState.valueOf(next()),
                existingUri = next().ifEmpty { null },
            )
        }
        val unmatched = List(unmatchedCount) {
            EpisodeFolderMatcher.Unmatched(
                file = EpisodeFolderMatcher.ScannedEpisodeFile(
                    uri = next(),
                    displayName = next(),
                    relativePath = next(),
                ),
                reason = EpisodeFolderMatcher.UnmatchedReason.valueOf(next()),
            )
        }
        EpisodeFolderMatcher.Result(proposals, unmatched)
    }.getOrNull()
}

private val EpisodeScanResultSaver =
    listSaver<EpisodeFolderMatcher.Result?, String>(
        save = { encodeEpisodeScanResult(it) },
        restore = { decodeEpisodeScanResult(it) },
    )

private val EpisodeScanCheckedSaver = listSaver<Set<String>, String>(
    save = { if (it.size > MAX_SAVED_RESULT_ROWS) emptyList() else it.toList() },
    restore = { it.toSet() },
)

private const val MAX_SAVED_RESULT_ROWS = 300
private const val MATCH_PROGRESS_STEP = 16

/**
 * The single scan phase state. Walking (SAF I/O, total unknown) and
 * Matching (files × titles, total known) are both "busy": every
 * trigger — Pick/Rescan, Change folder, the result checkboxes and
 * Apply — stays locked until the phase returns to [Idle], so a stale
 * result can never be applied while its replacement is computed and
 * two scans can never race.
 */
private sealed interface EpisodeScanPhase {
    data object Idle : EpisodeScanPhase
    data object Walking : EpisodeScanPhase
    data class Matching(val done: Int, val total: Int) : EpisodeScanPhase
}

/**
 * Library-wide offline episode folder scan (issue #408).
 *
 * The folder is picked once through SAF (`OpenDocumentTree`) and the grant
 * persisted, so rescans need no permission and no broad storage access is
 * ever requested. Scanning is recursive but bounded; matches are only
 * proposals until the user confirms the checked rows.
 */
@Composable
fun EpisodeFolderScanDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Folder/result/checkboxes survive rotation (result capped by its
    // saver). The phase deliberately does not: the scan coroutine is
    // cancelled with the old composition, and a restored busy phase
    // would strand the dialog on a spinner with no scan running.
    var folderUri by rememberSaveable { mutableStateOf(vm.episodeScanFolderUri) }
    var phase by remember { mutableStateOf<EpisodeScanPhase>(EpisodeScanPhase.Idle) }
    val scanning = phase != EpisodeScanPhase.Idle
    // Generation of the latest scan; a superseded scan's late result
    // (or failure toast) is dropped instead of overwriting newer state.
    var scanGeneration by remember { mutableIntStateOf(0) }
    var result by rememberSaveable(stateSaver = EpisodeScanResultSaver) {
        mutableStateOf<EpisodeFolderMatcher.Result?>(null)
    }
    var truncated by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable(stateSaver = EpisodeScanCheckedSaver) {
        mutableStateOf<Set<String>>(emptySet())
    }

    val appliedMsg = stringResource(R.string.folder_scan_applied)
    val appliedPartialMsg = stringResource(R.string.folder_scan_applied_partial)
    val failedMsg = stringResource(R.string.folder_scan_failed)

    fun proposalKey(proposal: EpisodeFolderMatcher.Proposal): String =
        "${proposal.itemId}|${proposal.season}|${proposal.episode}|${proposal.file.uri}"

    // One checked copy per episode: checking a copy unchecks any
    // other copy of the same episode, so Apply never has to guess
    // which of two checked files the user meant.
    fun toggleChecked(proposal: EpisodeFolderMatcher.Proposal, value: Boolean) {
        val key = proposalKey(proposal)
        checked = if (value) {
            val sameEpisode = result?.proposals.orEmpty()
                .filter {
                    it.itemId == proposal.itemId &&
                        it.season == proposal.season &&
                        it.episode == proposal.episode
                }
                .map { proposalKey(it) }
                .toSet()
            (checked - sameEpisode) + key
        } else {
            checked - key
        }
    }

    fun scan(uriString: String) {
        if (uriString.isBlank() || scanning) return
        val generation = ++scanGeneration
        // Invalidate any previous result up front: while this scan
        // runs there is nothing stale left to check or Apply, and a
        // failed rescan cannot resurrect the old proposals.
        result = null
        checked = emptySet()
        truncated = false
        phase = EpisodeScanPhase.Walking
        // Match against the library as it was when the scan started,
        // not whatever it becomes while the folder walk runs.
        val itemsSnapshot = vm.items
        var job: Job? = null
        job = scope.launch {
            try {
                val scanned = withContext(Dispatchers.IO) {
                    try {
                        scanEpisodeFolder(context, Uri.parse(uriString))
                    } catch (e: CancellationException) {
                        // Dismiss/rotation must actually stop the walk, not
                        // turn into a "scan failed" toast after dispose.
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                if (generation != scanGeneration) return@launch
                if (scanned == null) {
                    Toast.makeText(context, failedMsg, Toast.LENGTH_LONG).show()
                    return@launch
                }
                // Matching is files × library work — keep it off the main
                // thread, but stay in the busy phase (with i/N progress)
                // until it finishes: this is the phase that used to run
                // with no indicator and every button live again.
                phase = EpisodeScanPhase.Matching(0, scanned.first.size)
                val matched = withContext(Dispatchers.Default) {
                    EpisodeFolderMatcher.match(scanned.first, itemsSnapshot) { done, total ->
                        // Dismiss cancels the scope; surface that inside
                        // the CPU loop instead of matching to completion.
                        if (job?.isCancelled == true) throw CancellationException()
                        // Throttle state writes: thousands of files must
                        // not recompose the dialog per file.
                        if (done == total || done % MATCH_PROGRESS_STEP == 0) {
                            phase = EpisodeScanPhase.Matching(done, total)
                        }
                    }
                }
                if (generation != scanGeneration) return@launch
                truncated = scanned.second
                result = matched
                // New assignments default on; conflicts (replacing a
                // different file) and already-assigned rows default off.
                checked = matched.proposals
                    .filter { it.state == EpisodeFolderMatcher.ProposalState.New }
                    .map { proposalKey(it) }
                    .toSet()
            } finally {
                if (generation == scanGeneration) {
                    phase = EpisodeScanPhase.Idle
                }
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            folderUri = uri.toString()
            vm.setEpisodeScanFolderUri(uri.toString())
            scan(uri.toString())
        }
    }

    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = onDismiss,
        containerColor = p.popupContainerColor(),
        title = {
            Text(
                stringResource(R.string.folder_scan_title),
                fontWeight = FontWeight.Bold,
                color = p.text
            )
        },
        text = {
            Column {
                Text(
                    stringResource(R.string.folder_scan_desc),
                    fontSize = 13.sp,
                    color = p.muted
                )
                Spacer(Modifier.height(12.dp))
                val currentPhase = phase
                if (currentPhase is EpisodeScanPhase.Walking) {
                    ToolIndeterminateProgress(
                        label = stringResource(R.string.folder_scan_scanning)
                    )
                } else if (currentPhase is EpisodeScanPhase.Matching) {
                    ToolDeterminateProgress(
                        label = stringResource(R.string.folder_scan_matching),
                        done = currentPhase.done,
                        total = currentPhase.total
                    )
                } else if (result == null) {
                    PrimaryButton(
                        text = stringResource(
                            if (folderUri.isBlank()) R.string.folder_scan_pick
                            else R.string.folder_scan_rescan
                        ),
                        onClick = {
                            if (folderUri.isBlank()) folderPicker.launch(null)
                            else scan(folderUri)
                        }
                    )
                    if (folderUri.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            text = stringResource(R.string.folder_scan_change),
                            onClick = { folderPicker.launch(null) }
                        )
                    }
                } else {
                    val matched = result!!
                    Text(
                        stringResource(
                            R.string.folder_scan_summary,
                            matched.proposals.distinctBy { proposalKey(it) }.size,
                            matched.unmatched.distinctBy { it.file.uri }.size
                        ),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    if (truncated) {
                        Text(
                            stringResource(R.string.folder_scan_truncated),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(
                            matched.proposals.distinctBy { proposalKey(it) },
                            key = { proposalKey(it) }
                        ) { proposal ->
                            val key = proposalKey(proposal)
                            val isChecked = key in checked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Checkbox) {
                                        toggleChecked(proposal, !isChecked)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { value ->
                                        toggleChecked(proposal, value)
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${proposal.itemTitle} • S${proposal.season}E${proposal.episode}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        proposal.file.relativePath,
                                        fontSize = 11.sp,
                                        color = p.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        stringResource(
                                            when (proposal.state) {
                                                EpisodeFolderMatcher.ProposalState.New ->
                                                    R.string.folder_scan_state_new
                                                EpisodeFolderMatcher.ProposalState.AlreadyAssigned ->
                                                    R.string.folder_scan_state_assigned
                                                EpisodeFolderMatcher.ProposalState.Conflict ->
                                                    R.string.folder_scan_state_conflict
                                            },
                                            (proposal.score * 100).toInt()
                                        ),
                                        fontSize = 11.sp,
                                        color = p.muted
                                    )
                                }
                            }
                        }
                        if (matched.unmatched.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    stringResource(R.string.folder_scan_unmatched),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text
                                )
                            }
                            items(
                                matched.unmatched.distinctBy { it.file.uri },
                                key = { it.file.uri }
                            ) { unmatched ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                ) {
                                    Text(
                                        unmatched.file.relativePath,
                                        fontSize = 12.sp,
                                        color = p.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        stringResource(
                                            when (unmatched.reason) {
                                                EpisodeFolderMatcher.UnmatchedReason.NoEpisodeNumber ->
                                                    R.string.folder_scan_reason_no_episode
                                                EpisodeFolderMatcher.UnmatchedReason.NoTitleMatch ->
                                                    R.string.folder_scan_reason_no_title
                                                EpisodeFolderMatcher.UnmatchedReason.AmbiguousTitle ->
                                                    R.string.folder_scan_reason_ambiguous
                                            }
                                        ),
                                        fontSize = 11.sp,
                                        color = p.muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            // Apply exists only in Idle: during Walking/Matching the
            // result is already invalidated and this stays hidden.
            if (result != null && !scanning) {
                // Episodes, not rows: two copies of one episode are
                // one assignment, and the label must not promise more
                // changes than Apply can make.
                // Pass every checked copy to the matcher (hunt8 C9):
                // distinctBy here kept the first copy and bypassed
                // its two-copies-cancel-out ambiguity rule. The
                // label counts distinct episodes.
                val accepted = result!!.proposals
                    .filter { proposalKey(it) in checked }
                val acceptedEpisodes = accepted
                    .distinctBy { Triple(it.itemId, it.season, it.episode) }.size
                TextButton(
                    enabled = accepted.isNotEmpty(),
                    onClick = {
                        // Revalidated in the matcher against the
                        // current library; the toast reports episodes
                        // that actually changed, plus any skipped
                        // because the library moved since the scan.
                        val count = vm.applyScannedEpisodeFiles(accepted)
                        val skipped = acceptedEpisodes - count
                        Toast.makeText(
                            context,
                            if (skipped > 0) {
                                String.format(appliedPartialMsg, count, skipped)
                            } else {
                                String.format(appliedMsg, count)
                            },
                            Toast.LENGTH_LONG
                        ).show()
                        onDismiss()
                    }
                ) {
                    Text(
                        stringResource(R.string.folder_scan_apply, acceptedEpisodes),
                        color = p.primaryForeground
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = p.muted)
            }
        }
    )
}

private val VIDEO_EXTENSIONS = listOf(
    ".mkv", ".mp4", ".m4v", ".avi", ".mov", ".webm", ".ts", ".m2ts",
    ".wmv", ".flv", ".mpg", ".mpeg", ".3gp", ".ogv"
)

/**
 * Recursive SAF walk with hard bounds (depth 6, 5,000 video files,
 * 20,000 total entries visited) so a huge or cyclic provider tree
 * cannot hang the scan: bounding only video files left a tree of
 * millions of non-video entries/directories walking unbounded. Returns
 * the files and whether a bound cut the walk short. Cancellation is
 * checked periodically in the cursor loop, so dismissing or rotating
 * the dialog stops the IO instead of walking to completion. Descendant
 * URIs are built with [DocumentsContract.buildDocumentUriUsingTree], so
 * the persisted tree grant covers playback after reboot — same rule as
 * the form picker.
 */
internal suspend fun scanEpisodeFolder(
    context: Context,
    treeUri: Uri
): Pair<List<EpisodeFolderMatcher.ScannedEpisodeFile>, Boolean> {
    val out = mutableListOf<EpisodeFolderMatcher.ScannedEpisodeFile>()
    var truncated = false
    var visited = 0
    val rootId = DocumentsContract.getTreeDocumentId(treeUri)
    // Provider aliases/cycles: a directory document already walked
    // (or a file document already collected) is never entered or
    // emitted twice — duplicates crashed the result list's lazy keys
    // and could loop until the entry bound.
    val walkedDirIds = mutableSetOf<String>()
    val collectedFileIds = mutableSetOf<String>()

    suspend fun walk(documentId: String, relativeDir: String, depth: Int) {
        if (!walkedDirIds.add(documentId)) return
        currentCoroutineContext().ensureActive()
        if (out.size >= MAX_SCAN_FILES || visited >= MAX_SCAN_ENTRIES) {
            truncated = true
            return
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                visited++
                // The cursor loop blocks on provider IO; without this
                // check a cancelled scan kept walking the whole tree.
                if (visited % CANCELLATION_CHECK_INTERVAL == 0) {
                    currentCoroutineContext().ensureActive()
                }
                if (out.size >= MAX_SCAN_FILES || visited > MAX_SCAN_ENTRIES) {
                    truncated = true
                    return
                }
                val docId = if (cursor.isNull(0)) null else cursor.getString(0)
                val name = if (cursor.isNull(1)) null else cursor.getString(1)
                val mime = if (cursor.isNull(2)) null else cursor.getString(2)
                if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                val relativePath = if (relativeDir.isEmpty()) name else "$relativeDir/$name"
                when {
                    mime == DocumentsContract.Document.MIME_TYPE_DIR -> {
                        if (depth < MAX_SCAN_DEPTH) {
                            walk(docId, relativePath, depth + 1)
                        } else {
                            truncated = true
                        }
                    }
                    mime?.startsWith("video/") == true ||
                        VIDEO_EXTENSIONS.any { name.endsWith(it, ignoreCase = true) } -> {
                        if (!collectedFileIds.add(docId)) continue
                        out += EpisodeFolderMatcher.ScannedEpisodeFile(
                            uri = DocumentsContract
                                .buildDocumentUriUsingTree(treeUri, docId).toString(),
                            displayName = name,
                            relativePath = relativePath
                        )
                    }
                }
            }
        }
    }

    walk(rootId, "", 0)
    return out to truncated
}

private const val MAX_SCAN_DEPTH = 6
private const val MAX_SCAN_FILES = 5_000
private const val MAX_SCAN_ENTRIES = 20_000
private const val CANCELLATION_CHECK_INTERVAL = 64
