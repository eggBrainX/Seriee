package com.seriee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Loading surfaces follow the active theme, like Settings tiles and
 * Calendar cards: Metro is a square accent tile, Cyber a chamfered
 * neon panel, Glass/Liquid/Frost a rounded glass surface (Frost the
 * matte member), Neo-Brutalism a thick-bordered card. One shape +
 * surface pair drives every loading row, banner, snackbar, and the
 * startup error card so they cannot drift per screen.
 */
internal fun themedLoadingShape(p: SeriePalette): Shape = when {
    p.isMetro -> RoundedCornerShape(0.dp)
    p.isCyber -> CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp)
    p.isNeoBrutalist -> RoundedCornerShape(8.dp)
    p.isGlass -> RoundedCornerShape(24.dp)
    else -> RoundedCornerShape(18.dp)
}

/** Foreground that stays AA on [themedLoadingSurface]. */
internal fun themedLoadingForeground(p: SeriePalette): Color =
    if (p.isMetro) p.onAccent else p.text

internal fun themedLoadingMuted(p: SeriePalette): Color =
    if (p.isMetro) p.onAccent.copy(alpha = 0.88f) else p.muted

internal fun themedLoadingAccent(p: SeriePalette): Color =
    if (p.isMetro) p.onAccent else p.accentForeground

@Composable
internal fun Modifier.themedLoadingSurface(p: SeriePalette): Modifier {
    val shape = themedLoadingShape(p)
    return this.then(
        when {
            // Metro: flat accent tile, square corners.
            p.isMetro -> Modifier.clip(shape).background(p.accent)
            // Cyber / Glass / Liquid / Frost: glass rendering (Cyber
            // gets its neon frame from liquidGlass, Frost stays matte
            // through its milkier palette surfaces).
            p.isCyber || p.isGlass -> Modifier.liquidGlass(shape = shape)
            // Neo-Brutalism: opaque card, thick border.
            p.isNeoBrutalist -> Modifier
                .clip(shape)
                .background(p.card)
                .border(2.dp, p.border, shape)
            else -> Modifier
                .clip(shape)
                .background(p.card)
                .border(1.dp, p.border, shape)
        }
    )
}

/**
 * Themed indeterminate loading row: palette spinner (static under
 * Reduce Motion via [SerieeCircularProgress]) + label on the theme
 * surface, announced as one polite TalkBack live region (merged
 * descendants; the spinner itself carries no semantics, hunt7 D8).
 * Sits over the custom background like every other card.
 */
@Composable
internal fun SerieeLoadingRow(
    text: String,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true
) {
    val p = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .themedLoadingSurface(p)
            .semantics(mergeDescendants = true) {
                contentDescription = text
                liveRegion = LiveRegionMode.Polite
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        SerieeCircularProgress(
            modifier = Modifier.size(20.dp).clearAndSetSemantics {},
            color = themedLoadingAccent(p),
            strokeWidth = 2.5.dp
        )
        Text(
            text,
            color = themedLoadingMuted(p),
            fontSize = 13.sp,
            fontWeight = if (p.isNeoBrutalist || p.isMetro) FontWeight.Bold else FontWeight.Normal
        )
    }
}
