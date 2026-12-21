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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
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
 * Loading follows the active theme, in shape as well as colour:
 * - Metro: square accent tile, on-accent text/spinner, no border/glass.
 * - Cyber: chamfered neon panel (via [liquidGlass]'s cyber branch),
 *   monospace uppercase label, neon foreground spinner.
 * - Glass / Liquid / Frost: rounded translucent glass via [liquidGlass]
 *   (sheen for Liquid, matte for Frost), so a custom background photo
 *   shows through exactly as it does behind other cards.
 * - Neo-Brutalism: thick border + hard shadow via [liquidGlass]'s Neo
 *   branch, monospace label.
 * - Every other style: rounded palette card with a palette border.
 *
 * Reduce Motion: the spinner is [SerieeCircularProgress] (frozen static
 * arc under Reduce Motion) and skeletons are static blocks — there is no
 * shimmer animation to disable.
 *
 * Every placeholder is one TalkBack node: the label is announced politely
 * when it appears, and the decorative skeleton blocks and spinner carry no
 * semantics of their own (no fake percentages, no duplicate nodes).
 */

/** Theme shape for a loading surface/block at the given corner radius. */
internal fun themedLoadingShape(p: SeriePalette, radius: Dp): Shape = when {
    p.isMetro -> RectangleShape
    // Chamfer stays proportional even for pill-shaped chips.
    p.isCyber -> CutCornerShape(
        topStart = radius.coerceAtMost(18.dp),
        bottomEnd = radius.coerceAtMost(18.dp)
    )
    p.isNeoBrutalist -> RoundedCornerShape(8.dp)
    else -> RoundedCornerShape(radius)
}

/** Label/spinner colour that stays AA on the themed loading surface. */
internal fun loadingForeground(p: SeriePalette): Color =
    if (p.isMetro) p.onAccent else p.text

internal fun loadingSpinnerColor(p: SeriePalette): Color =
    if (p.isMetro) p.onAccent else p.accentForeground

/** Skeleton block colour: derived from the surface's own foreground. */
internal fun loadingBlockColor(p: SeriePalette, strong: Boolean): Color =
    loadingForeground(p).copy(alpha = if (strong) 0.28f else 0.14f)

/**
 * Themed surface for a loading placeholder. Metro gets the solid accent
 * tile; Cyber/Neo/Glass/Liquid/Frost go through [liquidGlass] so the
 * chamfer, thick border + shadow, or translucent glass + sheen match the
 * rest of the theme (including over a custom background photo).
 */
@Composable
internal fun Modifier.loadingSurface(p: SeriePalette, shape: Shape): Modifier = when {
    p.isMetro -> this.clip(shape).background(p.accent)
    p.isCyber || p.isNeoBrutalist || p.isGlass -> this.liquidGlass(shape = shape)
    else -> this
        .clip(shape)
        .background(p.card)
        .border(1.dp, p.border, shape)
}

@Composable
private fun LoadingLabel(label: String, p: SeriePalette, onLoadingSurface: Boolean = true) {
    Text(
        if (p.isCyber || p.isNeoBrutalist) label.uppercase() else label,
        fontSize = 13.sp,
        fontFamily = if (p.isCyber || p.isNeoBrutalist) {
            FontFamily.Monospace
        } else {
            FontFamily.Default
        },
        fontWeight = FontWeight.SemiBold,
        color = if (onLoadingSurface) loadingForeground(p) else p.text
    )
}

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
            // On the page background (not an accent tile), so the AA
            // foreground accent is the themed spinner colour here.
            color = p.accentForeground,
            strokeWidth = 2.dp
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (p.isCyber || p.isNeoBrutalist) label.uppercase() else label,
            fontSize = 12.sp,
            fontFamily = if (p.isCyber || p.isNeoBrutalist) {
                FontFamily.Monospace
            } else {
                FontFamily.Default
            },
            color = p.text
        )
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
    val shape = themedLoadingShape(p, 16.dp)
    Box(
        modifier = modifier
            .size(size)
            .loadingSurface(p, shape)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            }
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        // Faint QR-like blocks behind the status, purely decorative and
        // static (no shimmer, so Reduce Motion needs no special case).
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
                                .clip(themedLoadingShape(p, 8.dp))
                                .background(loadingBlockColor(p, (row + col) % 2 == 0))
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
                color = loadingSpinnerColor(p),
                strokeWidth = 3.dp
            )
            LoadingLabel(label, p)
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
    val shape = themedLoadingShape(p, 16.dp)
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
                .loadingSurface(p, shape)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center
        ) {
            SerieeCircularProgress(
                modifier = Modifier.size(32.dp).clearAndSetSemantics {},
                color = loadingSpinnerColor(p),
                strokeWidth = 3.dp
            )
        }
        // Caption lines, in the theme's block shape/colour.
        listOf(0.85f, 0.6f).forEach { fraction ->
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(12.dp)
                    .clip(themedLoadingShape(p, 6.dp))
                    .background(p.muted.copy(alpha = 0.35f))
                    .clearAndSetSemantics {}
            )
        }
        // Below the poster block, on the dialog surface — not on the
        // (possibly Metro accent) loading surface itself.
        LoadingLabel(label, p, onLoadingSurface = false)
    }
}
