package com.seriee.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.HealthIssue
import com.seriee.app.data.HealthIssueKind

/** Pending confirmation as [kind, count, itemId...] so rotation keeps it. */
private val HealthIssueSaver = listSaver<HealthIssue?, String>(
    save = { issue ->
        if (issue == null) emptyList()
        else listOf(issue.kind.name, issue.count.toString()) + issue.itemIds
    },
    restore = { saved ->
        if (saved.size < 3) {
            null
        } else {
            runCatching {
                HealthIssue(
                    kind = HealthIssueKind.valueOf(saved[0]),
                    itemIds = saved.drop(2),
                    count = saved[1].toInt()
                )
            }.getOrNull()
        }
    }
)

/**
 * Library health check (issue #407): scans the library, lists every
 * finding grouped by kind, and offers a confirmed per-item fix.
 * Rescans after each applied fix so the list always reflects reality.
 */
@Composable
fun LibraryHealthDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
    onOpenTitle: (String) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var issues by remember { mutableStateOf<List<HealthIssue>?>(null) }
    // Confirmations survive rotation; a rescan that no longer lists
    // the finding clears them below instead of applying stale state.
    var pendingFix by rememberSaveable(stateSaver = HealthIssueSaver) {
        mutableStateOf<HealthIssue?>(null)
    }
    var pendingClear by rememberSaveable(stateSaver = HealthIssueSaver) {
        mutableStateOf<HealthIssue?>(null)
    }
    // Fix/refetch in flight is view-model state, not dialog state:
    // rotation must not unlock a running fix and let a second one
    // start on the same title.
    val busyId = vm.healthFixBusyId
    // A rescan over an already-shown list: the old list stays visible
    // (never blanked) but is labelled as being rechecked and its fix
    // buttons lock until the fresh result lands.
    var rescanning by remember { mutableStateOf(false) }
    var scanGeneration by remember { mutableIntStateOf(0) }
    // Set on dispose so a refetch callback landing after the dialog was
    // closed (or rotated away) does not toast or bump state nobody sees;
    // the poster itself is already applied by the view model, and a
    // reopened dialog rescans on entry.
    var disposed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { disposed = true }
    }
    // Bump to rescan after a fix lands.
    var scanTick by remember { mutableStateOf(0) }

    val fixedToast = stringResource(R.string.health_fixed, "%1\$s")
    val refetchFailed = stringResource(R.string.health_refetch_failed, "%1\$s")

    LaunchedEffect(scanTick, vm.items) {
        val generation = ++scanGeneration
        if (issues != null) rescanning = true
        try {
            issues = vm.libraryHealthIssues()
        } finally {
            // Only the newest scan clears the indicator: a superseded
            // scan finishing late must not hide that its replacement
            // is still checking.
            if (generation == scanGeneration) rescanning = false
        }
    }

    // A finished rescan invalidates a confirmation for a finding it
    // no longer lists (fixed elsewhere, title edited/deleted).
    LaunchedEffect(issues) {
        val current = issues ?: return@LaunchedEffect
        if (pendingFix != null && pendingFix !in current) pendingFix = null
        if (pendingClear != null && pendingClear !in current) pendingClear = null
    }

    // Shared repair path: lock the rows, wait for the view model to
    // commit, and only then toast + rescan. Toasting/rescanning on
    // click raced the IO repair and briefly re-listed the fixed issue.
    fun applyFix(issue: HealthIssue, title: String) {
        if (busyId != null || rescanning) return
        vm.applyHealthFix(issue) { committed ->
            if (disposed) return@applyHealthFix
            if (committed) {
                Toast.makeText(
                    context,
                    fixedToast.format(title),
                    Toast.LENGTH_SHORT
                ).show()
            }
            scanTick++
        }
    }

    pendingFix?.let { issue ->
        val item = vm.items.firstOrNull { it.id == issue.primaryId }
        val fixLabel = healthFixLabel(issue.kind)
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { pendingFix = null },
            containerColor = p.popupContainerColor(),
            title = {
                Text(
                    stringResource(R.string.health_confirm_title),
                    fontWeight = FontWeight.Bold,
                    color = p.text
                )
            },
            text = {
                Column {
                    Text(
                        stringResource(
                            R.string.health_confirm_desc,
                            fixLabel,
                            item?.title.orEmpty()
                        ),
                        color = p.muted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    if (issue.kind == HealthIssueKind.DuplicateTitle) {
                        // Enumerate every copy: merging deletes all but
                        // the survivor, and same-title entries can be
                        // intentional remakes the user keeps separately.
                        Spacer(Modifier.height(8.dp))
                        issue.itemIds.forEach { copyId ->
                            val copy = vm.items.firstOrNull { it.id == copyId }
                            if (copy != null) {
                                val marker = if (copyId == issue.primaryId) "✓ " else "• "
                                Text(
                                    "$marker${copy.title} — " +
                                        "${copy.watchedEpisodes}/${copy.totalEpisodes}" +
                                        (copy.linkedSeason?.let { " • S$it" } ?: ""),
                                    color = p.text,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingFix = null
                    // One fix at a time, and none while a rescan is
                    // replacing the list the fix came from.
                    if (busyId != null || rescanning) {
                        return@TextButton
                    }
                    if (issue.kind == HealthIssueKind.MissingPoster ||
                        issue.kind == HealthIssueKind.BrokenPoster
                    ) {
                        // Poster fixes refetch first; clearing is the
                        // secondary action on the row itself.
                        vm.refetchPoster(issue.primaryId) { ok ->
                            if (disposed) return@refetchPoster
                            if (ok) {
                                Toast.makeText(
                                    context,
                                    fixedToast.format(item?.title.orEmpty()),
                                    Toast.LENGTH_SHORT
                                ).show()
                                scanTick++
                            } else {
                                Toast.makeText(
                                    context,
                                    refetchFailed.format(item?.title.orEmpty()),
                                    Toast.LENGTH_LONG
                                ).show()
                                // The title may have changed under the
                                // search; show current findings.
                                scanTick++
                            }
                        }
                    } else {
                        applyFix(issue, item?.title.orEmpty())
                    }
                }) {
                    Text(stringResource(R.string.health_apply), color = p.primaryForeground)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingFix = null }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // Clearing a poster discards the stored reference — it goes through
    // the same confirmation as every other fix (health_desc promises
    // "Nothing changes until you confirm a fix").
    pendingClear?.let { issue ->
        val item = vm.items.firstOrNull { it.id == issue.primaryId }
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { pendingClear = null },
            containerColor = p.popupContainerColor(),
            title = {
                Text(
                    stringResource(R.string.health_confirm_title),
                    fontWeight = FontWeight.Bold,
                    color = p.text
                )
            },
            text = {
                Text(
                    stringResource(
                        R.string.health_confirm_desc,
                        stringResource(R.string.health_fix_clear_poster),
                        item?.title.orEmpty()
                    ),
                    color = p.muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingClear = null
                    applyFix(
                        issue.copy(kind = HealthIssueKind.BrokenPoster),
                        item?.title.orEmpty()
                    )
                }) {
                    Text(stringResource(R.string.health_apply), color = p.primaryForeground)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClear = null }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    AlertDialog(
        shape = themedMenuShape(p),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = onDismiss,
        containerColor = p.popupContainerColor(),
        title = {
            Text(
                stringResource(R.string.health_title),
                fontWeight = FontWeight.Bold,
                color = p.text
            )
        },
        text = {
            Column {
                Text(
                    stringResource(R.string.health_desc),
                    color = p.muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(12.dp))
                val current = issues
                // Rescan/repair header: the previous list stays on
                // screen below, clearly marked as not final yet.
                if (current != null && (rescanning || busyId != null)) {
                    ToolIndeterminateProgress(
                        label = stringResource(
                            if (busyId != null) R.string.health_repairing
                            else R.string.health_rescanning
                        ),
                        small = true
                    )
                    Spacer(Modifier.height(8.dp))
                }
                when {
                    current == null -> ToolIndeterminateProgress(
                        label = stringResource(R.string.health_scanning)
                    )
                    current.isEmpty() -> Column {
                        Text(
                            stringResource(R.string.health_all_good),
                            color = p.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            stringResource(R.string.health_all_good_desc, vm.items.size),
                            color = p.muted,
                            fontSize = 13.sp
                        )
                    }
                    else -> {
                        Text(
                            stringResource(R.string.health_issue_count, current.size),
                            color = p.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 420.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                current,
                                key = { "${it.kind}-${it.itemIds.joinToString()}" }
                            ) { issue ->
                                HealthIssueRow(
                                    vm = vm,
                                    issue = issue,
                                    refetching = busyId == issue.primaryId,
                                    // While a refetch, a repair or a
                                    // rescan runs, every row's fix buttons
                                    // lock: concurrent fixes could mutate
                                    // the title being worked on, and a fix
                                    // from the stale pre-rescan list could
                                    // act on an issue that no longer exists.
                                    fixEnabled = busyId == null && !rescanning,
                                    onFix = { pendingFix = issue },
                                    onClearPoster = { pendingClear = issue },
                                    onOpen = { onOpenTitle(issue.primaryId) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close), color = p.primaryForeground)
            }
        }
    )
}

@Composable
private fun HealthIssueRow(
    vm: SerieeViewModel,
    issue: HealthIssue,
    refetching: Boolean,
    fixEnabled: Boolean,
    onFix: () -> Unit,
    onClearPoster: () -> Unit,
    onOpen: () -> Unit
) {
    val p = LocalPalette.current
    val item = vm.items.firstOrNull { it.id == issue.primaryId }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item != null) {
                Poster(
                    url = item.poster,
                    modifier = Modifier.size(width = 36.dp, height = 52.dp)
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    healthKindTitle(issue.kind),
                    color = p.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    item?.title.orEmpty(),
                    color = p.muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            healthKindDescription(issue),
            color = p.muted,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (issue.kind) {
                HealthIssueKind.UnratedCompleted,
                HealthIssueKind.StatusMismatch -> {
                    SecondaryButton(
                        text = stringResource(R.string.health_fix_open),
                        onClick = onOpen,
                        enabled = fixEnabled
                    )
                }
                HealthIssueKind.MissingPoster -> {
                    PrimaryButton(
                        text = if (refetching) {
                            stringResource(R.string.health_refetching)
                        } else {
                            stringResource(R.string.health_fix_refetch_poster)
                        },
                        onClick = onFix,
                        enabled = fixEnabled && !refetching
                    )
                }
                HealthIssueKind.BrokenPoster -> {
                    PrimaryButton(
                        text = if (refetching) {
                            stringResource(R.string.health_refetching)
                        } else {
                            stringResource(R.string.health_fix_refetch_poster)
                        },
                        onClick = onFix,
                        enabled = fixEnabled && !refetching
                    )
                    SecondaryButton(
                        text = stringResource(R.string.health_fix_clear_poster),
                        onClick = onClearPoster,
                        enabled = fixEnabled
                    )
                }
                else -> {
                    PrimaryButton(
                        text = healthFixLabel(issue.kind),
                        onClick = onFix,
                        enabled = fixEnabled
                    )
                    SecondaryButton(
                        text = stringResource(R.string.health_fix_open),
                        onClick = onOpen,
                        enabled = fixEnabled
                    )
                }
            }
        }
    }
}

@Composable
private fun healthKindTitle(kind: HealthIssueKind): String = stringResource(
    when (kind) {
        HealthIssueKind.DuplicateTitle -> R.string.health_kind_duplicate
        HealthIssueKind.MissingPoster -> R.string.health_kind_missing_poster
        HealthIssueKind.BrokenPoster -> R.string.health_kind_broken_poster
        HealthIssueKind.ProgressOverTotal -> R.string.health_kind_progress_over
        HealthIssueKind.OrphanLinkage -> R.string.health_kind_orphan_linkage
        HealthIssueKind.BrokenEpisodeFile -> R.string.health_kind_broken_file
        HealthIssueKind.EmptySeason -> R.string.health_kind_empty_season
        HealthIssueKind.StaleAiring -> R.string.health_kind_stale_airing
        HealthIssueKind.UnratedCompleted -> R.string.health_kind_unrated
        HealthIssueKind.StatusMismatch -> R.string.health_kind_status_mismatch
        HealthIssueKind.OrphanEpisodeData -> R.string.health_kind_orphan_data
    }
)

@Composable
private fun healthKindDescription(issue: HealthIssue): String = when (issue.kind) {
    HealthIssueKind.DuplicateTitle ->
        stringResource(R.string.health_kind_duplicate_desc, issue.count)
    HealthIssueKind.BrokenEpisodeFile ->
        stringResource(R.string.health_kind_broken_file_desc, issue.count)
    HealthIssueKind.EmptySeason ->
        stringResource(R.string.health_kind_empty_season_desc, issue.count)
    HealthIssueKind.OrphanEpisodeData ->
        stringResource(R.string.health_kind_orphan_data_desc, issue.count)
    HealthIssueKind.MissingPoster -> stringResource(R.string.health_kind_missing_poster_desc)
    HealthIssueKind.BrokenPoster -> stringResource(R.string.health_kind_broken_poster_desc)
    HealthIssueKind.ProgressOverTotal -> stringResource(R.string.health_kind_progress_over_desc)
    HealthIssueKind.OrphanLinkage -> stringResource(R.string.health_kind_orphan_linkage_desc)
    HealthIssueKind.StaleAiring -> stringResource(R.string.health_kind_stale_airing_desc)
    HealthIssueKind.UnratedCompleted -> stringResource(R.string.health_kind_unrated_desc)
    HealthIssueKind.StatusMismatch -> stringResource(R.string.health_kind_status_mismatch_desc)
}

@Composable
private fun healthFixLabel(kind: HealthIssueKind): String = stringResource(
    when (kind) {
        HealthIssueKind.DuplicateTitle -> R.string.health_fix_merge
        HealthIssueKind.MissingPoster,
        HealthIssueKind.BrokenPoster -> R.string.health_fix_refetch_poster
        HealthIssueKind.ProgressOverTotal -> R.string.health_fix_clamp
        HealthIssueKind.OrphanLinkage -> R.string.health_fix_unlink
        HealthIssueKind.BrokenEpisodeFile -> R.string.health_fix_remove_files
        HealthIssueKind.EmptySeason -> R.string.health_fix_repair_seasons
        HealthIssueKind.StaleAiring -> R.string.health_fix_clear_airing
        HealthIssueKind.OrphanEpisodeData -> R.string.health_fix_prune
        HealthIssueKind.UnratedCompleted,
        HealthIssueKind.StatusMismatch -> R.string.health_fix_open
    }
)
