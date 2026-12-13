package com.seriee.app.data

import kotlin.math.floor
import kotlin.random.Random

/**
 * Spin Wheel random pick (issue #418): pure, seedable selection logic.
 *
 * The wheel is drawn with segment `i` starting at
 * `rotation - 90 + i * sweep` degrees (Canvas angles: 0 = east, clockwise
 * positive) and the pointer fixed at the top (-90 degrees). The winner
 * segment's centre must land on the pointer, so the final rotation has to
 * satisfy `rotation ≡ -(winner + 0.5) * sweep (mod 360)`.
 * [spinTargetRotation] computes that final rotation and
 * [spinSegmentAtPointer] is its inverse; both are unit-tested so the
 * animated wheel can never land on a different title than the one picked.
 */
data class SpinFilters(
    val statuses: Set<WatchStatus> = setOf(WatchStatus.PlanToWatch, WatchStatus.Watching),
    /** Genre/tag name to require (matched against tags, case-insensitive); null = any. */
    val tag: String? = null,
    val type: MediaType? = null,
    /** Max per-episode duration in minutes; null = any. Titles with an
     *  unknown duration are excluded while a cap is set — the cap is a
     *  promise ("under 30 minutes"), not a guess. */
    val maxDurationMin: Int? = null,
    val excludeRecent: Boolean = true
)

/** Most segments drawn on the wheel; larger pools are sampled. */
const val SPIN_MAX_SEGMENTS = 12

/**
 * Titles eligible for a spin, in library order. When [SpinFilters.excludeRecent]
 * would empty the pool (everything matching was spun recently), the recent
 * exclusion is dropped instead of dead-ending the spin.
 */
fun spinCandidates(
    items: List<MediaItem>,
    filters: SpinFilters,
    recentIds: List<String> = emptyList()
): List<MediaItem> {
    val matching = items.filter { item ->
        item.status in filters.statuses &&
            (filters.type == null || item.type == filters.type) &&
            (filters.tag == null || item.tags.any { it.equals(filters.tag, ignoreCase = true) }) &&
            (filters.maxDurationMin == null ||
                (item.episodeDurationMin in 1..filters.maxDurationMin))
    }
    if (!filters.excludeRecent || recentIds.isEmpty()) return matching
    val fresh = matching.filter { it.id !in recentIds }
    return fresh.ifEmpty { matching }
}

/** Index of the winning candidate, uniform in `[0, count)`. */
fun pickSpinWinnerIndex(count: Int, random: Random): Int {
    require(count > 0) { "no candidates to spin" }
    return random.nextInt(count)
}

/**
 * The titles actually drawn on the wheel plus the winner's segment index.
 * Pools up to [SPIN_MAX_SEGMENTS] are drawn whole; larger pools keep the
 * winner and sample the rest with [random], then shuffle so the winner's
 * position is not predictable from library order.
 */
fun spinWheelSegments(
    candidates: List<MediaItem>,
    winnerIndex: Int,
    random: Random,
    maxSegments: Int = SPIN_MAX_SEGMENTS
): Pair<List<MediaItem>, Int> {
    require(candidates.isNotEmpty()) { "no candidates to spin" }
    require(winnerIndex in candidates.indices) { "winner outside candidates" }
    if (candidates.size <= maxSegments) return candidates to winnerIndex
    val winner = candidates[winnerIndex]
    val others = candidates.filterIndexed { index, _ -> index != winnerIndex }
        .shuffled(random)
        .take(maxSegments - 1)
    val segments = (others + winner).shuffled(random)
    return segments to segments.indexOf(winner)
}

/**
 * Final wheel rotation (degrees, clockwise) for a spin starting at
 * [currentRotation]: [extraTurns] full turns plus whatever is needed for
 * [winnerSegment]'s centre (offset by [jitterFraction] of a segment,
 * clamped to ±0.35 so the pointer never rests on a border) to stop under
 * the top pointer. Always greater than [currentRotation] when
 * [extraTurns] >= 1, so the wheel only ever spins forward.
 */
fun spinTargetRotation(
    currentRotation: Float,
    segmentCount: Int,
    winnerSegment: Int,
    extraTurns: Int = 5,
    jitterFraction: Float = 0f
): Float {
    require(segmentCount > 0) { "wheel needs segments" }
    require(winnerSegment in 0 until segmentCount) { "winner segment outside wheel" }
    val sweep = 360f / segmentCount
    val jitter = jitterFraction.coerceIn(-0.35f, 0.35f) * sweep
    // Residue the final rotation must have for the winner centre (+ jitter)
    // to sit under the pointer.
    val residue = (-(winnerSegment + 0.5f) * sweep - jitter).mod(360f)
    val currentResidue = currentRotation.mod(360f)
    var delta = (residue - currentResidue).mod(360f)
    if (delta < 1f) delta += 360f
    return currentRotation + extraTurns.coerceAtLeast(0) * 360f + delta
}

/** Segment under the top pointer at [rotation]; inverse of [spinTargetRotation]. */
fun spinSegmentAtPointer(rotation: Float, segmentCount: Int): Int {
    require(segmentCount > 0) { "wheel needs segments" }
    val sweep = 360f / segmentCount
    val turned = (-rotation).mod(360f)
    return floor(turned / sweep).toInt().coerceIn(0, segmentCount - 1)
}
