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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    var folderUri by remember { mutableStateOf(vm.episodeScanFolderUri) }
    var scanning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<EpisodeFolderMatcher.Result?>(null) }
    var truncated by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf<Set<String>>(emptySet()) }

    val appliedMsg = stringResource(R.string.folder_scan_applied)
    val failedMsg = stringResource(R.string.folder_scan_failed)

    fun proposalKey(proposal: EpisodeFolderMatcher.Proposal): String =
        "${proposal.itemId}|${proposal.season}|${proposal.episode}|${proposal.file.uri}"

    fun scan(uriString: String) {
        if (uriString.isBlank() || scanning) return
        scanning = true
        scope.launch {
            val scanned = withContext(Dispatchers.IO) {
                runCatching { scanEpisodeFolder(context, Uri.parse(uriString)) }.getOrNull()
            }
            scanning = false
            if (scanned == null) {
                Toast.makeText(context, failedMsg, Toast.LENGTH_LONG).show()
                return@launch
            }
            // Matching is files × library work — keep it off the main thread.
            val matched = withContext(Dispatchers.Default) {
                EpisodeFolderMatcher.match(scanned.first, vm.items)
            }
            truncated = scanned.second
            result = matched
            // New assignments default on; conflicts (replacing a different
            // file) and already-assigned rows default off.
            checked = matched.proposals
                .filter { it.state == EpisodeFolderMatcher.ProposalState.New }
                .map { proposalKey(it) }
                .toSet()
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
        onDismissRequest = onDismiss,
        containerColor = p.surface,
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
                if (scanning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Spacer(Modifier.padding(horizontal = 6.dp))
                        Text(stringResource(R.string.folder_scan_scanning), color = p.text)
                    }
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
                            matched.proposals.size,
                            matched.unmatched.size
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
                        items(matched.proposals, key = { proposalKey(it) }) { proposal ->
                            val key = proposalKey(proposal)
                            val isChecked = key in checked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Checkbox) {
                                        checked = if (isChecked) checked - key else checked + key
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { value ->
                                        checked = if (value) checked + key else checked - key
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
                            items(matched.unmatched, key = { it.file.uri }) { unmatched ->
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
            if (result != null && !scanning) {
                TextButton(
                    enabled = checked.isNotEmpty(),
                    onClick = {
                        val accepted = result!!.proposals.filter { proposalKey(it) in checked }
                        val count = vm.applyScannedEpisodeFiles(accepted)
                        Toast.makeText(
                            context,
                            String.format(appliedMsg, count),
                            Toast.LENGTH_LONG
                        ).show()
                        onDismiss()
                    }
                ) {
                    Text(
                        stringResource(R.string.folder_scan_apply, checked.size),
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
 * Recursive SAF walk with hard bounds (depth 6, 5,000 video files) so a
 * huge or cyclic provider tree cannot hang the scan. Returns the files
 * and whether a bound cut the walk short. Descendant URIs are built with
 * [DocumentsContract.buildDocumentUriUsingTree], so the persisted tree
 * grant covers playback after reboot — same rule as the form picker.
 */
internal suspend fun scanEpisodeFolder(
    context: Context,
    treeUri: Uri
): Pair<List<EpisodeFolderMatcher.ScannedEpisodeFile>, Boolean> {
    val out = mutableListOf<EpisodeFolderMatcher.ScannedEpisodeFile>()
    var truncated = false
    var visited = 0
    val rootId = DocumentsContract.getTreeDocumentId(treeUri)

    suspend fun walk(documentId: String, relativeDir: String, depth: Int) {
        if (out.size >= MAX_SCAN_FILES) {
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
                if (out.size >= MAX_SCAN_FILES) {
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
