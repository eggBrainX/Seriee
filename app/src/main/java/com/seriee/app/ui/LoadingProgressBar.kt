package com.seriee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.seriee.app.data.LoadingThemeKind
import com.seriee.app.data.loadingThemeKind

/**
 * Loading surfaces that follow the active theme (Egi, 2026-12-21):
 * every bar, step row and progress banner in the migration/import/PDF
 * package resolves its shape and colours from the active palette —
 * Metro square accent tiles, Cyber chamfered neon, Glass/Liquid
 * translucent sheen over the custom background, Frost matte glass,
 * Neo-Brutalist thick borders with hard shadow. Nothing here hardcodes
 * a colour or a corner radius that bypasses the theme: shapes go
 * through the project's own [RoundedCornerShape], which already
 * dispatches to Metro squares / Cyber chamfers, and surfaces go
 * through [liquidGlass], which dispatches Neo/Cyber/glass rendering.
 * Reduce Motion freezes every indeterminate variant and collapses the
 * determinate fill animation (via [GradientProgressBar]/motionSpec).
 */

internal fun SeriePalette.loadingThemeKind(): LoadingThemeKind =
    loadingThemeKind(
        isMetro = isMetro,
        isCyber = isCyber,
        isNeoBrutalist = isNeoBrutalist,
        isGlass = isGlass,
        isLiquidGlass = isLiquidGlass
    )

/**
 * Banner/card wrapping a progress block, dressed by the active theme:
 * [liquidGlass] renders Neo-Brutalist thick border + hard shadow,
 * Cyber chamfered neon panel, Glass/Liquid translucent sheen (so a
 * custom background photo stays consistent behind it), Frost the same
 * surface with its matte, milkier tint and weaker sheen, and Metro a
 * flat square tile. The tint is the palette card token, never opaque
 * hardcoded white/black, so text tokens keep their contrast.
 */
@Composable
internal fun LoadingProgressCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(16.dp),
                tint = p.card,
                blurRadius = 12.dp,
                refractionHeight = 8.dp,
                refractionAmount = 14.dp,
                chromaticAberration = false
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

/**
 * Theme-aware progress bar. A null [fraction] means the total is not
 * known yet — an indeterminate bar in the active theme's style
 * (Neo-Brutalist sliding block, Cyber sweeping cells, Metro square
 * accent sweep, glass/Frost rounded sweep), never a determinate 0%
 * pretending to measure. A known fraction uses [GradientProgressBar]
 * with the palette primary/accent pair: Neo thick-bordered bar, Cyber
 * chamfered cells, Metro square accent fill, glass/Frost rounded
 * gradient over a translucent track. TalkBack progress semantics come
 * from the underlying bars; Reduce Motion freezes/collapses motion.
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
            modifier = modifier.fillMaxWidth(),
            colors = listOf(p.primary, p.accent),
            track = if (p.isGlass) {
                // Translucent track so the custom background / glass
                // sheet shows through consistently instead of an
                // opaque chip slab.
                if (p.isLight) {
                    androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.08f)
                } else {
                    androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f)
                }
            } else {
                p.chip
            }
        )
        return
    }
    when (p.loadingThemeKind()) {
        LoadingThemeKind.NeoBrutalist -> NeoBrutalistIndeterminateProgressBar(
            modifier = modifier.fillMaxWidth(),
            fillColor = p.primary,
            trackColor = p.chip,
            borderColor = p.border,
            shadowColor = p.border
        )
        LoadingThemeKind.Cyber -> CyberIndeterminateProgressBar(
            modifier = modifier.fillMaxWidth(),
            fillColor = p.accent,
            trackColor = p.chip
        )
        // Metro: RoundedCornerShape(50) dispatches to a square, and
        // the fill is the flat Metro accent (primary), no gradient.
        LoadingThemeKind.Metro -> SerieeLinearProgress(
            modifier = modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50)),
            color = p.primary,
            trackColor = p.chip
        )
        // Glass / Liquid / Frost: rounded sweep in the palette accent
        // foreground over the translucent chip track.
        LoadingThemeKind.Liquid,
        LoadingThemeKind.Frost,
        LoadingThemeKind.Glass -> SerieeLinearProgress(
            modifier = modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(50)),
            color = p.primaryForeground,
            trackColor = p.chip
        )
    }
}

/**
 * Step indicators dressed by the active theme: Metro square accent
 * tiles, Cyber chamfered neon cells, Neo-Brutalist thick-bordered
 * boxes, glass/Frost rounded chips. Completed steps fill with the
 * palette primary, the current step with accent, upcoming steps stay
 * on the chip token. Decorative for TalkBack — the phase label beside
 * it is the live-region announcement.
 */
@Composable
internal fun LoadingStepRow(
    currentStep: Int,
    stepCount: Int,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(stepCount) { index ->
            val fill = when {
                index < currentStep -> p.primary
                index == currentStep -> p.accent
                else -> p.chip
            }
            val shape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(shape)
                    .background(fill)
                    .then(
                        if (p.isNeoBrutalist) {
                            Modifier.border(2.5.dp, p.border, shape)
                        } else if (p.isCyber) {
                            Modifier.border(1.dp, p.accent, shape)
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (index < currentStep) "✓" else "${index + 1}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) {
                        FontFamily.Monospace
                    } else {
                        FontFamily.Default
                    },
                    color = when {
                        index < currentStep -> p.onPrimary
                        index == currentStep -> p.onAccent
                        else -> p.muted
                    }
                )
            }
            if (index < stepCount - 1) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (p.isNeoBrutalist) 3.dp else 2.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (index < currentStep) p.primary else p.chip
                        )
                )
            }
        }
    }
}
