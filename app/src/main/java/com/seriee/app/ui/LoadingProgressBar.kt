package com.seriee.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * Theme-aware progress for long operations (loading audit A6/A8/A14).
 * A null [fraction] means the total is not known yet — an indeterminate
 * bar in the active theme's style (Neo-Brutalist block, Cyber cells, or
 * the standard sweep), never a determinate 0% pretending to measure.
 * A known fraction uses [GradientProgressBar], which already follows the
 * palette/theme shape, exposes progress semantics for TalkBack and
 * collapses its fill animation under Reduce Motion; the indeterminate
 * variants freeze under Reduce Motion too.
 */
@Composable
internal fun LoadingProgressBar(
    fraction: Float?,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    if (fraction != null) {
        GradientProgressBar(
            fraction = fraction.coerceIn(0f, 1f),
            modifier = modifier.fillMaxWidth()
        )
        return
    }
    when {
        p.isNeoBrutalist -> NeoBrutalistIndeterminateProgressBar(
            modifier = modifier.fillMaxWidth(),
            fillColor = p.primary,
            trackColor = p.chip
        )
        p.isCyber -> CyberIndeterminateProgressBar(
            modifier = modifier.fillMaxWidth(),
            fillColor = p.primary,
            trackColor = p.chip
        )
        else -> SerieeLinearProgress(
            modifier = modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(50)),
            color = p.primaryForeground,
            trackColor = p.chip
        )
    }
}
