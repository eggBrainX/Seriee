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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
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
 * once cancelling is no longer safe.
 *
 * Loading follows the active theme, like every other surface: colours
 * come from [LocalPalette] (never hardcoded), shapes come from the
 * package's shadowed RoundedCornerShape/CircleShape (Metro square,
 * Cyber chamfer, rounded elsewhere), the card/banner surface is
 * [liquidGlass] (Neo-Brutalist thick border + hard shadow, Cyber
 * chamfered neon panel, Glass/Liquid translucent sheen — the banner
 * opts into the Liquid lens over the custom background — Frost matte
 * glass, Metro flat accent tile), and the bar is the theme's own
 * progress component (Neo/Cyber segmented bars, Metro square accent
 * bar, rounded glass bar). Every indeterminate variant is static
 * under Reduce Motion, and the step text is a polite live region for
 * TalkBack. There is no skeleton in this package (restore/export
 * shapes are not preview-shaped, audit P4).
 */

@Composable
internal fun processKindLabel(kind: ProcessKind): String = stringResource(
    when (kind) {
        ProcessKind.RESTORE -> R.string.process_restore_title
        ProcessKind.RESTORE_PREVIEW -> R.string.process_preview_title
        ProcessKind.EXPORT_BACKUP -> R.string.process_export_title
        ProcessKind.EXPORT_PDF -> R.string.process_pdf_title
        ProcessKind.EXPORT_CSV -> R.string.process_csv_title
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
        ProcessStep.RENDER -> R.string.process_step_render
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
            state.doneBytes.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            total.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
        )
    } else if (state.progressUnit == ProcessProgressUnit.PAGES) {
        stringResource(
            R.string.process_progress_pages,
            percent,
            state.doneBytes.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            total.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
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
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024 -> "$safe B"
        safe < 1024 * 1024 ->
            String.format(java.util.Locale.US, "%.0f KB", safe / kb)
        safe < 1024L * 1024 * 1024 ->
            String.format(java.util.Locale.US, "%.1f MB", safe / (kb * kb))
        else ->
            String.format(java.util.Locale.US, "%.2f GB", safe / (kb * kb * kb))
    }
}

@Composable
private fun ProcessProgressBar(state: ProcessStatusState, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val fraction = state.fraction
    when {
        // Neo-Brutalist: thick-bordered bar with hard shadow; its
        // indeterminate sibling rests static under Reduce Motion.
        p.isNeoBrutalist -> if (fraction != null) {
            NeoBrutalistProgressBar(
                fraction = fraction,
                modifier = modifier.fillMaxWidth(),
                fillColor = p.primary,
                trackColor = p.chip,
            )
        } else {
            NeoBrutalistIndeterminateProgressBar(
                modifier = modifier.fillMaxWidth(),
                fillColor = p.primary,
                trackColor = p.chip,
            )
        }
        // Cyber: segmented neon energy bar; indeterminate sweep is
        // static under Reduce Motion.
        p.isCyber -> if (fraction != null) {
            CyberProgressBar(
                fraction = fraction,
                modifier = modifier.fillMaxWidth(),
                height = 8.dp,
            )
        } else {
            CyberIndeterminateProgressBar(
                modifier = modifier.fillMaxWidth(),
                fillColor = p.primary,
                trackColor = p.chip,
                height = 8.dp,
            )
        }
        fraction != null -> LinearProgressIndicator(
            progress = { fraction },
            modifier = modifier
                .fillMaxWidth()
                .height(if (p.isMetro) 8.dp else 6.dp)
                // Shadowed shape: Metro renders this square, Glass/
                // Liquid/Frost rounded.
                .clip(RoundedCornerShape(50)),
            // Metro progress is the flat accent; glass themes use the
            // AA-safe primary foreground over the translucent track.
            color = if (p.isMetro) p.accent else p.primaryForeground,
            trackColor = p.chip,
        )
        else -> {
            // Indeterminate: SerieeLinearProgress freezes under Reduce
            // Motion and clears its semantics so TalkBack never hears
            // a fabricated percent.
            SerieeLinearProgress(
                modifier = modifier
                    .fillMaxWidth()
                    .height(if (p.isMetro) 8.dp else 6.dp)
                    .clip(RoundedCornerShape(50)),
                color = if (p.isMetro) p.accent else p.primaryForeground,
                trackColor = p.chip,
            )
        }
    }
}

/** Theme surface for the card/banner: see the file doc. */
@Composable
private fun Modifier.processSurface(banner: Boolean): Modifier {
    val p = LocalPalette.current
    return this.liquidGlass(
        shape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp),
        tint = p.card,
        blurRadius = 12.dp,
        refractionHeight = 12.dp,
        refractionAmount = 24.dp,
        chromaticAberration = false,
        elevated = banner,
        // Banner floats over the (possibly custom-photo) background:
        // Liquid gets its lens there; the in-sheet card has no
        // backdrop to refract and keeps the translucent sheen.
        lens = banner,
    )
}

@Composable
private fun processTitleFont(p: SeriePalette): FontFamily =
    if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default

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
            .processSurface(banner = false)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            title,
            fontSize = 15.sp,
            fontFamily = processTitleFont(p),
            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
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
                            // Shadowed CircleShape: Metro square accent
                            // tile, Cyber chamfer, round elsewhere.
                            .clip(CircleShape)
                            .background(
                                when {
                                    done -> p.success
                                    current && p.isMetro -> p.accent
                                    current && p.isGlass -> p.primary.copy(alpha = 0.86f)
                                    current -> p.primary
                                    else -> p.chip
                                }
                            )
                            .then(
                                when {
                                    p.isNeoBrutalist ->
                                        Modifier.border(2.dp, p.border, CircleShape)
                                    p.isCyber && current ->
                                        Modifier.border(
                                            1.dp,
                                            p.accent.copy(alpha = 0.8f),
                                            CircleShape,
                                        )
                                    else -> Modifier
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
                                color = when {
                                    current && p.isMetro -> contrastOn(p.accent)
                                    current -> p.onPrimary
                                    else -> p.muted
                                },
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        processStepLabel(step),
                        fontSize = 13.sp,
                        fontFamily = processTitleFont(p),
                        fontWeight = when {
                            current && p.isNeoBrutalist -> FontWeight.ExtraBold
                            current -> FontWeight.Bold
                            else -> FontWeight.Normal
                        },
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
        if (state.cancelling) {
            // Cancel accepted, job unwinding (a blocking provider
            // call cannot be force-killed): say so instead of
            // leaving the tap looking ignored (hunt7 A16). The bar
            // above keeps the theme/Reduce-Motion behaviour.
            Text(
                stringResource(R.string.process_cancelling),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = p.warningForeground,
            )
        } else if (state.cancellable) {
            TextButton(
                onClick = onCancel,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .then(
                        if (p.isNeoBrutalist) {
                            Modifier.border(2.dp, p.border, RoundedCornerShape(8.dp))
                        } else {
                            Modifier
                        }
                    ),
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
            .processSurface(banner = true)
            .clip(RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp))
            .clickable(role = Role.Button) { onOpen() }
            .semantics {
                contentDescription = "$title. $currentLabel. $openLabel"
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Text is folded into the banner's merged description;
            // only the cancel button stays its own node (M16).
            Column(Modifier.weight(1f).clearAndSetSemantics {}) {
                Text(
                    title,
                    fontSize = 13.sp,
                    fontFamily = processTitleFont(p),
                    fontWeight = if (p.isNeoBrutalist) {
                        FontWeight.ExtraBold
                    } else {
                        FontWeight.Bold
                    },
                    color = p.text,
                )
                Text(
                    when {
                        state.cancelling ->
                            stringResource(R.string.process_cancelling)
                        detail != null -> "$currentLabel — $detail"
                        else -> currentLabel
                    },
                    fontSize = 11.sp,
                    color = p.muted,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
                )
            }
            if (state.cancellable && !state.cancelling) {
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
        Box(Modifier.clearAndSetSemantics {}) { ProcessProgressBar(state) }
    }
}
