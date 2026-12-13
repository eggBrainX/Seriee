package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Poster-following accent (#458): while a title detail is open and the
 * opt-in toggle is on, the palette's primary/accent fills take the
 * poster's dominant colour ([accentFromPoster] already lifts it into a
 * vivid saturation/value band). Everything else — surfaces, text, signal
 * colours, style flags — stays exactly the resolved theme's, so the
 * theme/custom accent returns untouched the moment the detail closes or
 * the toggle goes off.
 *
 * Contrast safety is inherited, not re-derived here: [SeriePalette]'s
 * lazy `onPrimary`/`onAccent`/`primaryForeground`/`accentForeground`
 * tokens are pure functions of the fill colours, and copy() builds a
 * fresh instance, so text on (and in) the poster colour is adjusted to
 * WCAG AA against this palette's own backgrounds automatically.
 *
 * A null [posterColor] (toggle off, no detail open, poster missing or
 * too grey to yield a hue) returns [base] itself — the no-op path is
 * identity, never a re-derived approximation of the theme.
 */
fun applyPosterAccent(base: SeriePalette, posterColor: Color?): SeriePalette {
    if (posterColor == null) return base
    val accent = posterColor.copy(alpha = 1f)
    val accentSoft = when {
        // Neo-Brutalism paints accentSoft as a solid block (see basePalette).
        base.isNeoBrutalist -> accent
        // Reduce transparency flattened every translucent token in
        // opaque(); keep the soft tint flattened the same way.
        base.reduceTransparency -> accent.copy(alpha = 0.16f).compositeOver(base.bg)
        else -> accent.copy(alpha = 0.16f)
    }
    return base.copy(
        primary = accent,
        accent = accent,
        accentSoft = accentSoft
    )
}
