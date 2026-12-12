package com.seriee.app.ui

/**
 * Pure targeting rules for the offline player's "Finished watching?"
 * prompt (issue #353). A prompt is only armed when confirming it would
 * actually move progress forward to an unwatched target.
 */

/**
 * Episode chip tap: the chip plays episode [ep] of a season whose
 * watched count is [currentEp]. Confirming the prompt marks [ep]
 * watched, so it is only offered when [ep] is still unwatched
 * (including the final episode). Rewatching an already-watched
 * episode needs no prompt.
 */
internal fun chipWatchedPromptTarget(seasonNo: Int, currentEp: Int, ep: Int): Pair<Int, Int>? =
    if (ep > currentEp) seasonNo to ep else null

/**
 * Player buttons (VLC / MX / other): confirming marks the next
 * episode watched. No prompt at the last episode (the old code capped
 * the target back onto the current episode) and none for a movie that
 * is already watched; an unwatched movie still prompts to mark it.
 */
internal fun playerWatchedPromptTarget(
    isMovie: Boolean,
    seasonNo: Int,
    currentEp: Int,
    totalEp: Int
): Pair<Int, Int>? = when {
    isMovie -> if (currentEp < totalEp.coerceAtLeast(1)) 1 to 1 else null
    currentEp < totalEp -> seasonNo to (currentEp + 1)
    else -> null
}
