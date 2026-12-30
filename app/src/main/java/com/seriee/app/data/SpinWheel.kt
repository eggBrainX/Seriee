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
    // Duplicate library ids would draw duplicate segments.
    val matching = items.distinctBy { it.id }.filter { item ->
        item.status in filters.statuses &&
            (filters.type == null || item.type == filters.type) &&
            (filters.tag == null || item.tags.any {
                it.trim().equals(filters.tag.trim(), ignoreCase = true)
            }) &&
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
    val cap = maxSegments.coerceAtLeast(1)
    val unique = candidates.distinctBy { it.id }
    val winner = candidates[winnerIndex]
    val winnerUniqueIndex = unique.indexOfFirst { it.id == winner.id }
    if (unique.size <= cap) return unique to winnerUniqueIndex
    // Track the winner by index through the shuffle: indexOf on an
    // equal duplicate copy could point at the wrong segment.
    val otherIndices = unique.indices.filter { it != winnerUniqueIndex }
        .shuffled(random).take(cap - 1)
    val order = (otherIndices + winnerUniqueIndex).shuffled(random)
    return order.map { unique[it] } to order.indexOf(winnerUniqueIndex)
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

/** Statuses the Spin dialog can ever select; tag chips only count these. */
val SPIN_ELIGIBLE_STATUSES: Set<WatchStatus> = setOf(
    WatchStatus.PlanToWatch, WatchStatus.Watching, WatchStatus.OnHold
)

/**
 * Most common tags among spin-eligible titles (#516). Completed/Dropped
 * titles used to contribute chips that could only produce an empty
 * pool, and "Action"/"action "/" Action" counted as separate tags.
 * Grouping is trim/case-insensitive, each title counts once per tag,
 * and the displayed label is the most frequent original casing.
 */
fun spinTopTags(
    items: List<MediaItem>,
    limit: Int = 10,
    eligibleStatuses: Set<WatchStatus> = SPIN_ELIGIBLE_STATUSES,
): List<String> {
    val counts = mutableMapOf<String, Int>()
    val casings = mutableMapOf<String, MutableMap<String, Int>>()
    items.filter { it.status in eligibleStatuses }.forEach { item ->
        val seen = mutableSetOf<String>()
        item.tags.forEach { raw ->
            val label = raw.trim()
            if (label.isEmpty()) return@forEach
            val key = label.lowercase(java.util.Locale.ROOT)
            if (!seen.add(key)) return@forEach
            counts[key] = (counts[key] ?: 0) + 1
            val byCasing = casings.getOrPut(key) { mutableMapOf() }
            byCasing[label] = (byCasing[label] ?: 0) + 1
        }
    }
    return counts.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(limit)
        .map { (key, _) ->
            casings.getValue(key).entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, Int>> { it.value }
                        // Tie: prefer a normally-cased label over SHOUTING.
                        .thenBy { it.key == it.key.uppercase() && it.key != it.key.lowercase() }
                        .thenBy { it.key.lowercase() }
                )
                .first().key
        }
}

/**
 * Preview segments before a spin (#516): pools larger than the wheel
 * used to preview the first 12 titles in library order, so the same
 * titles always showed. A shuffle seeded by the pool's ids is stable
 * for a given pool (no flicker on recomposition) but spreads the
 * preview across the whole pool.
 */
fun spinPreviewSegments(
    candidates: List<MediaItem>,
    maxSegments: Int = SPIN_MAX_SEGMENTS,
): List<MediaItem> {
    if (maxSegments <= 0) return emptyList()
    val unique = candidates.distinctBy { it.id }
    if (unique.size <= maxSegments) return unique
    // Seed includes title/status so a renamed/re-statused pool does
    // not keep showing the same preview forever.
    val seed = unique.fold(17) { acc, item ->
        acc * 31 + item.id.hashCode() + item.title.hashCode() * 7 +
            item.status.ordinal * 13
    }
    return unique.shuffled(Random(seed)).take(maxSegments)
}

/** Filters + recent picks persisted across dialog sessions (#516). */
data class SpinPersistedState(
    val filters: SpinFilters = SpinFilters(),
    val recentIds: List<String> = emptyList(),
)

/** Line-based encoding for SharedPreferences; fields are URL-encoded. */
fun encodeSpinState(state: SpinPersistedState): String {
    fun enc(value: String) = java.net.URLEncoder.encode(value, "UTF-8")
    val f = state.filters
    return listOf(
        "v1",
        f.statuses.joinToString(",") { it.name },
        enc(f.tag.orEmpty()),
        f.type?.name.orEmpty(),
        f.maxDurationMin?.toString().orEmpty(),
        f.excludeRecent.toString(),
        state.recentIds.joinToString(",") { enc(it) },
    ).joinToString("|")
}

/** Inverse of [encodeSpinState]; null on any malformed/foreign value. */
fun decodeSpinState(raw: String?): SpinPersistedState? {
    if (raw.isNullOrBlank()) return null
    fun dec(value: String) = runCatching {
        java.net.URLDecoder.decode(value, "UTF-8")
    }.getOrNull()
    val parts = raw.split("|")
    if (parts.size != 7 || parts[0] != "v1") return null
    val statuses = parts[1].split(',').filter { it.isNotEmpty() }
        .mapNotNull { runCatching { WatchStatus.valueOf(it) }.getOrNull() }
        .filter { it in SPIN_ELIGIBLE_STATUSES }.toSet()
    if (statuses.isEmpty()) return null
    val decodedTag = dec(parts[2]) ?: return null
    if (decodedTag.length > 100) return null
    val tag = decodedTag.takeIf { it.isNotEmpty() }
    val type = if (parts[3].isEmpty()) null
        else runCatching { MediaType.valueOf(parts[3]) }.getOrNull() ?: return null
    val maxDuration = if (parts[4].isEmpty()) null
        else parts[4].toIntOrNull()?.takeIf { it in 1..1440 } ?: return null
    val excludeRecent = parts[5].toBooleanStrictOrNull() ?: return null
    val recent = if (parts[6].isEmpty()) emptyList()
        else parts[6].split(',').map { dec(it) ?: return null }
    return SpinPersistedState(
        filters = SpinFilters(statuses, tag, type, maxDuration, excludeRecent),
        recentIds = recent.filter { it.isNotBlank() }.distinct().take(10),
    )
}
