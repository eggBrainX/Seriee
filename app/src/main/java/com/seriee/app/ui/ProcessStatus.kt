package com.seriee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.ProcessKind
import com.seriee.app.data.ProcessProgressUnit
import com.seriee.app.data.ProcessStatusState
import com.seriee.app.data.ProcessStep

/**
 * Shared process-status UI (loading package A, issue #535): step list,
 * determinate percent only when the state carries a real byte total,
 * indeterminate bar otherwise, and an explicit cancel that disappears
 * once cancelling is no longer safe. Colours come from the theme
 * palette; the indeterminate bar is [SerieeLinearProgress], which
 * already freezes under Reduce Motion, and the step text is a polite
 * live region for TalkBack.
 */

@Composable
internal fun processKindLabel(kind: ProcessKind): String = stringResource(
    when (kind) {
        ProcessKind.RESTORE -> R.string.process_restore_title
        ProcessKind.RESTORE_PREVIEW -> R.string.process_preview_title
        ProcessKind.EXPORT_BACKUP -> R.string.process_export_title
    }
)

@Composable
internal fun processStepLabel(step: ProcessStep): String = stringResource(
    when (step) {
        ProcessStep.READ -> R.string.process_step_read
        ProcessStep.DECRYPT -> R.string.process_step_decrypt
        ProcessStep.CHECK -> R.string.process_step_check
        ProcessStep.COPY -> R.string.process_step_copy
        ProcessStep.APPLY -> R.string.process_step_apply
        ProcessStep.PREPARE -> R.string.process_step_prepare
        ProcessStep.ARCHIVE -> R.string.process_step_archive
        ProcessStep.ENCRYPT -> R.string.process_step_encrypt
        ProcessStep.WRITE -> R.string.process_step_write
    }
)

/** "62% · 3.8 MB of 6.2 MB" detail, or null when indeterminate. */
@Composable
private fun processProgressDetail(state: ProcessStatusState): String? {
    val percent = state.percent ?: return null
    val total = state.totalBytes ?: return null
    return if (state.progressUnit == ProcessProgressUnit.FILES) {
        stringResource(
            R.string.process_progress_files,
            percent,
            state.doneBytes.toInt(),
            total.toInt(),
        )
    } else {
        stringResource(
            R.string.process_progress_detail,
            percent,
            formatProcessBytes(state.doneBytes),
            formatProcessBytes(total),
        )
    }
}

internal fun formatProcessBytes(bytes: Long): String {
    val kb = 1024.0
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.0f KB", bytes / kb)
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (kb * kb))
    }
}

@Composable
private fun ProcessProgressBar(state: ProcessStatusState, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val fraction = state.fraction
    if (fraction != null) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = p.primaryForeground,
            trackColor = p.chip,
        )
    } else {
        // Indeterminate: SerieeLinearProgress freezes under Reduce
        // Motion and clears its semantics so TalkBack never hears a
        // fabricated percent.
        SerieeLinearProgress(
            modifier = modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = p.primaryForeground,
            trackColor = p.chip,
        )
    }
}

/**
 * Full status card shown inside the backup sheet while a process runs.
 * [onCancel] is only invoked from the cancel button, which is shown
 * only while [ProcessStatusState.cancellable]; past the commit point
 * the card says not to close Seriee instead.
 */
@Composable
internal fun ProcessStatusCard(
    state: ProcessStatusState,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val title = processKindLabel(state.kind)
    val currentLabel = processStepLabel(state.currentStep)
    val detail = processProgressDetail(state)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp))
            .background(p.card)
            .then(
                if (p.isNeoBrutalist) {
                    Modifier.border(2.dp, p.border, RoundedCornerShape(8.dp))
                } else {
                    Modifier.border(1.dp, p.border, RoundedCornerShape(16.dp))
                }
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = p.text,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.steps.forEachIndexed { index, step ->
                val done = state.isDone(step)
                val current = step == state.currentStep
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(if (p.isMetro) RoundedCornerShape(0.dp) else CircleShape)
                            .background(
                                when {
                                    done -> p.success
                                    current -> p.primary
                                    else -> p.chip
                                }
                            )
                            .clearAndSetSemantics {},
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = contrastOn(p.success),
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Text(
                                "${index + 1}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (current) p.onPrimary else p.muted,
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        processStepLabel(step),
                        fontSize = 13.sp,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            current -> p.text
                            done -> p.muted
                            else -> p.muted
                        },
                    )
                }
            }
        }
        ProcessProgressBar(state)
        // One polite announcement per step/percent change, instead of
        // TalkBack reading every row of the step list.
        Text(
            if (detail != null) "$currentLabel — $detail" else currentLabel,
            fontSize = 12.sp,
            color = p.muted,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (state.cancellable) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.process_cancel),
                    color = p.dangerForeground,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else {
            Text(
                stringResource(R.string.process_dont_close),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = p.warningForeground,
            )
        }
    }
}

/**
 * Compact global banner shown over the shell while a process runs and
 * its sheet is closed, so a restore/export never continues invisibly.
 * Tapping the banner reopens the sheet; the cancel affordance follows
 * the same safety rule as the card.
 */
@Composable
internal fun ProcessStatusBanner(
    state: ProcessStatusState,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val title = processKindLabel(state.kind)
    val currentLabel = processStepLabel(state.currentStep)
    val detail = processProgressDetail(state)
    val openLabel = stringResource(R.string.process_banner_open)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp))
            .background(p.card)
            .then(
                if (p.isNeoBrutalist) {
                    Modifier.border(2.dp, p.border, RoundedCornerShape(8.dp))
                } else {
                    Modifier.border(1.dp, p.border, RoundedCornerShape(16.dp))
                }
            )
            .clickable { onOpen() }
            .semantics { contentDescription = "$title. $currentLabel. $openLabel" }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                )
                Text(
                    if (detail != null) "$currentLabel — $detail" else currentLabel,
                    fontSize = 11.sp,
                    color = p.muted,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
                )
            }
            if (state.cancellable) {
                IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.process_cancel),
                        tint = p.dangerForeground,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        ProcessProgressBar(state)
    }
}
