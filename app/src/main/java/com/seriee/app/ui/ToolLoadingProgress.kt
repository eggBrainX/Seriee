package com.seriee.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared loading rows for the Library tools (episode folder scan,
 * screenshot import, library health).
 *
 * Colours always come from the active [SeriePalette]: the bar/spinner
 * uses the AA-safe `primaryForeground` token and the track the palette
 * `chip` surface, so every theme (including custom and high-contrast)
 * keeps the indicator visible without a hardcoded hue.
 *
 * TalkBack: the whole row is one merged live region. The determinate
 * form also exposes a real [ProgressBarRangeInfo] (done out of total)
 * instead of leaving the bar as an unlabelled graphic, and the
 * indeterminate form announces its stage label politely when it
 * appears or changes. The inner indicators clear their own semantics
 * so nothing is announced twice (and a frozen Reduce-Motion arc can
 * never announce a fake percentage).
 */

/** Fraction for a determinate bar, safe for empty/overrun totals. */
internal fun toolProgressFraction(done: Int, total: Int): Float =
    if (total <= 0) 0f else (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)

@Composable
internal fun ToolDeterminateProgress(
    label: String,
    done: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val safeTotal = total.coerceAtLeast(0)
    val safeDone = done.coerceIn(0, safeTotal)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "$label $safeDone / $safeTotal"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = safeDone.toFloat(),
                    range = 0f..safeTotal.toFloat().coerceAtLeast(1f),
                )
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = p.text, fontSize = 13.sp)
            Text(
                "$safeDone / $safeTotal",
                color = p.muted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        LinearProgressIndicator(
            progress = { toolProgressFraction(safeDone, safeTotal) },
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {},
            color = p.primaryForeground,
            trackColor = p.chip,
        )
    }
}

@Composable
internal fun ToolIndeterminateProgress(
    label: String,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    val p = LocalPalette.current
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
            contentDescription = label
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SerieeCircularProgress(
            modifier = Modifier
                .size(if (small) 14.dp else 20.dp)
                .clearAndSetSemantics {},
            color = p.primaryForeground,
            strokeWidth = 2.dp,
        )
        Text(label, color = p.text, fontSize = 13.sp)
    }
}
