package com.seriee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared loading affordances for background actions (issue #536): a status
 * row for short work, and same-size skeleton placeholders for content that
 * is being encoded/rendered (QR codes, the share card) so the layout does
 * not jump when the real content lands.
 *
 * Every placeholder is one TalkBack node: the label is announced politely
 * when it appears, and the decorative skeleton blocks and spinner carry no
 * semantics of their own (no fake percentages, no duplicate nodes). Colours
 * come from the active palette — card/chip surfaces, palette text, and the
 * AA foreground accent for the spinner — so placeholders follow the theme
 * instead of hard-coding a grey.
 */

/** Spinner + label row announced as one polite live region. */
@Composable
internal fun LoadingStatusRow(
    label: String,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    Row(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SerieeCircularProgress(
            modifier = Modifier.size(16.dp).clearAndSetSemantics {},
            color = p.accentForeground,
            strokeWidth = 2.dp
        )
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp, color = p.text)
    }
}

/**
 * Same-size placeholder shown while a QR code is encoded off the main
 * thread. [size] matches the rendered QR so nothing shifts when it lands.
 */
@Composable
internal fun QrSkeletonPlaceholder(
    label: String,
    size: Dp = 240.dp,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(p.card)
            .border(if (p.isNeoBrutalist) 2.dp else 1.dp, p.border, shape)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            }
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        // Faint QR-like blocks behind the status, purely decorative.
        Column(
            modifier = Modifier.clearAndSetSemantics {},
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            repeat(3) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(3) { col ->
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(if (p.isNeoBrutalist) 4.dp else 8.dp))
                                .background(
                                    p.muted.copy(
                                        alpha = if ((row + col) % 2 == 0) 0.28f else 0.14f
                                    )
                                )
                        )
                    }
                }
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SerieeCircularProgress(
                modifier = Modifier.size(28.dp).clearAndSetSemantics {},
                color = p.accentForeground,
                strokeWidth = 3.dp
            )
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.text
            )
        }
    }
}

/**
 * Skeleton of the share-card preview (poster block + caption lines) shown
 * from the Share Card tap until the rendered card is ready.
 */
@Composable
internal fun ShareCardSkeleton(
    label: String,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(shape)
                .background(p.chip)
                .border(if (p.isNeoBrutalist) 2.dp else 1.dp, p.border, shape)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center
        ) {
            SerieeCircularProgress(
                modifier = Modifier.size(32.dp).clearAndSetSemantics {},
                color = p.accentForeground,
                strokeWidth = 3.dp
            )
        }
        // Caption lines.
        listOf(0.85f, 0.6f).forEach { fraction ->
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(p.muted.copy(alpha = 0.28f))
                    .clearAndSetSemantics {}
            )
        }
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.text
        )
    }
}
