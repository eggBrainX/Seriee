package com.seriee.app.data

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Watch Recommended + unfinished-title rules (issue #600).
 *
 * Pure, deterministic logic: the same library, candidates and feedback
 * always produce the same ranking, so the swipe card never reshuffles
 * under the user's finger and the scoring is unit-testable without
 * Android. Taste comes only from titles the user rated highly
 * ([HIGH_RATING]..5 stars); nothing is inferred from unrated titles.
 */

/** Persisted swipe feedback: what was skipped, and the taste it implies. */
data class RecommendationFeedback(
    /** Candidate keys the user skipped; never suggested again. */
    val skippedKeys: Set<String> = emptySet(),
    /** Normalised tag -> times a skipped title carried it (demotion). */
    val skippedTagCounts: Map<String, Int> = emptyMap(),
    /** MediaType name -> times a skipped title had it (demotion). */
    val skippedTypeCounts: Map<String, Int> = emptyMap(),
    /** Normalised tag -> times an added title carried it (boost). */
    val addedTagCounts: Map<String, Int> = emptyMap(),
    /** MediaType name -> times an added title had it (boost). */
    val addedTypeCounts: Map<String, Int> = emptyMap(),
) {
    fun withSkip(candidate: MetadataResult): RecommendationFeedback = copy(
        skippedKeys = skippedKeys + WatchRecommended.keyOf(candidate),
        skippedTagCounts = bump(skippedTagCounts, candidate.tags),
        skippedTypeCounts = bump(skippedTypeCounts, listOf(candidate.type.name)),
    )

    fun withoutSkip(candidate: MetadataResult): RecommendationFeedback = copy(
        skippedKeys = skippedKeys - WatchRecommended.keyOf(candidate),
        skippedTagCounts = unbump(skippedTagCounts, candidate.tags),
        skippedTypeCounts = unbump(skippedTypeCounts, listOf(candidate.type.name)),
    )

    fun withAdd(candidate: MetadataResult): RecommendationFeedback = copy(
        addedTagCounts = bump(addedTagCounts, candidate.tags),
        addedTypeCounts = bump(addedTypeCounts, listOf(candidate.type.name)),
    )

    fun withoutAdd(candidate: MetadataResult): RecommendationFeedback = copy(
        addedTagCounts = unbump(addedTagCounts, candidate.tags),
        addedTypeCounts = unbump(addedTypeCounts, listOf(candidate.type.name)),
    )

    private fun bump(counts: Map<String, Int>, raw: List<String>): Map<String, Int> {
        val out = counts.toMutableMap()
        raw.map(WatchRecommended::normaliseTag).filter { it.isNotEmpty() }.distinct()
            .forEach { out[it] = (out[it] ?: 0) + 1 }
        return out
    }

    private fun unbump(counts: Map<String, Int>, raw: List<String>): Map<String, Int> {
        val out = counts.toMutableMap()
        raw.map(WatchRecommended::normaliseTag).filter { it.isNotEmpty() }.distinct()
            .forEach { tag ->
                val next = (out[tag] ?: 0) - 1
                if (next <= 0) out.remove(tag) else out[tag] = next
            }
        return out
    }
}

/** One scored suggestion plus the title that explains it. */
data class Recommendation(
    val candidate: MetadataResult,
    val score: Double,
    /** The high-rated library title this is most similar to. */
    val similarToTitle: String,
    /** The user's rating (stars) for [similarToTitle]. */
    val similarToRating: Int,
    /** Shared normalised tags with [similarToTitle], for display/tests. */
    val sharedTags: List<String>,
)

enum class RecommendationEmptyReason {
    /** No library title rated [WatchRecommended.HIGH_RATING]+ with tags. */
    InsufficientRatings,

    /** Taste exists, but every candidate is owned, skipped or unmatched. */
    NoCandidates,
}

data class RecommendationResult(
    val recommendations: List<Recommendation>,
    val emptyReason: RecommendationEmptyReason?,
)

object WatchRecommended {
    /** Stars at/above which a library title counts as taste evidence. */
    const val HIGH_RATING = 4

    /** Stable identity for a candidate across Discover refreshes. */
    fun keyOf(candidate: MetadataResult): String =
        if (candidate.sourceId.isNotBlank()) {
            "${candidate.source}|${candidate.type.name}|${candidate.sourceId}"
        } else {
            "title|${normaliseTitle(candidate.title)}"
        }

    fun normaliseTag(raw: String): String = raw.trim().lowercase(java.util.Locale.ROOT)

    fun normaliseTitle(raw: String): String =
        raw.trim().lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ")

    /**
     * Rank [candidates] (existing Discover/metadata results) against the
     * user's high-rated library titles.
     *
     * Score per candidate:
     * - for every high-rated title, shared tags contribute
     *   `(rating - 2) * shared / sqrt(candidateTags * titleTags)`
     *   (a 5-star title pulls harder than a 4-star one; the sqrt term
     *   stops tag-stuffed titles from winning on volume alone);
     * - a type match with a high-rated title adds a small
     *   rating-weighted bonus;
     * - feedback learning: each skipped tag/type demotes, each added
     *   tag/type boosts, capped so old swipes cannot drown taste;
     * - community score/popularity are tiny tie-breakers only.
     *
     * Candidates already in the library (same source id, or same
     * normalised title from another source) and previously skipped
     * candidates are excluded. A candidate needs at least one shared
     * tag with a high-rated title — an unexplained suggestion is never
     * shown. Ties break by title, then key, so the order is stable.
     */
    fun recommend(
        library: List<MediaItem>,
        candidates: List<MetadataResult>,
        feedback: RecommendationFeedback,
        limit: Int = 20,
    ): RecommendationResult {
        // Rating capped at 5 (crafted data cannot super-weight);
        // duplicate copies of one taste title count once.
        val taste = library.filter {
            it.rating in HIGH_RATING..5 &&
                it.tags.any { tag -> normaliseTag(tag).isNotEmpty() }
        }.distinctBy {
            if (it.sourceId.isNotBlank()) {
                "${it.source}|${it.type}|${it.sourceId}|${it.linkedSeason}"
            } else "title|${normaliseTitle(it.title)}|${it.linkedSeason}"
        }
        if (taste.isEmpty()) {
            return RecommendationResult(
                emptyList(),
                RecommendationEmptyReason.InsufficientRatings,
            )
        }
        val ownedKeys = library
            .filter { it.sourceId.isNotBlank() }
            .map { "${it.source}|${it.type.name}|${it.sourceId}" }
            .toSet()
        val scored = candidates
            .distinctBy { keyOf(it) }
            .filter { candidate ->
                // Owned check is season/year aware (LibraryMatch):
                // a remake or later season sharing a name can still
                // be recommended.
                keyOf(candidate) !in ownedKeys &&
                    findLibraryItem(library, candidate) == null &&
                    keyOf(candidate) !in feedback.skippedKeys
            }
            .mapNotNull { candidate -> score(candidate, taste, feedback) }
            .sortedWith(
                compareByDescending<Recommendation> { it.score }
                    .thenBy { normaliseTitle(it.candidate.title) }
                    .thenBy { keyOf(it.candidate) }
            )
            .take(limit.coerceAtLeast(0))
        return RecommendationResult(
            scored,
            if (scored.isEmpty()) RecommendationEmptyReason.NoCandidates else null,
        )
    }

    private fun score(
        candidate: MetadataResult,
        taste: List<MediaItem>,
        feedback: RecommendationFeedback,
    ): Recommendation? {
        val candidateTags = candidate.tags
            .map(::normaliseTag).filter { it.isNotEmpty() }.toSet()
        if (candidateTags.isEmpty()) return null

        var total = 0.0
        var best: MediaItem? = null
        var bestContribution = 0.0
        var bestShared: List<String> = emptyList()
        for (item in taste) {
            val itemTags = item.tags.map(::normaliseTag)
                .filter { it.isNotEmpty() }.toSet()
            val shared = candidateTags.intersect(itemTags)
            if (shared.isEmpty()) continue
            val weight = (item.rating.coerceIn(1, 5) - 2).coerceAtLeast(1).toDouble()
            val overlap = shared.size / sqrt(
                (candidateTags.size * itemTags.size).toDouble()
            )
            var contribution = weight * overlap * 10.0
            if (item.type == candidate.type) contribution += weight * 0.5
            total += contribution
            val currentBest = best
            if (contribution > bestContribution ||
                (contribution == bestContribution &&
                    (currentBest == null || item.title < currentBest.title))
            ) {
                best = item
                bestContribution = contribution
                bestShared = shared.sorted()
            }
        }
        val anchor = best ?: return null

        // Learned feedback, capped per signal so it nudges, not rules.
        val skippedTagHits = candidateTags.sumOf {
            (feedback.skippedTagCounts[it] ?: 0).coerceAtMost(3)
        }
        val addedTagHits = candidateTags.sumOf {
            (feedback.addedTagCounts[it] ?: 0).coerceAtMost(3)
        }
        total -= skippedTagHits * 1.5
        total += addedTagHits * 1.0
        total -= (feedback.skippedTypeCounts[candidate.type.name] ?: 0)
            .coerceAtMost(3) * 1.0
        total += (feedback.addedTypeCounts[candidate.type.name] ?: 0)
            .coerceAtMost(3) * 0.75

        // Tiny deterministic tie-breakers from the source itself.
        total += candidate.averageScore.coerceIn(0, 100) / 100.0 * 0.5
        if (candidate.popularity > 0) total += ln(1.0 + candidate.popularity) * 0.01

        // A candidate demoted to a negative score is not suggested.
        if (total <= 0.0) return null
        return Recommendation(
            candidate = candidate,
            score = total,
            similarToTitle = anchor.title,
            similarToRating = anchor.rating.coerceIn(1, 5),
            sharedTags = bestShared,
        )
    }
}

/** Per-title snooze/dismiss state for the unfinished card. */
data class UnfinishedDismissal(
    /** Hide until this epoch millis (snooze); 0 = not snoozed. */
    val snoozedUntil: Long = 0L,
    /**
     * Activity baseline the user dismissed. Watching again moves the
     * baseline past this value and the title can surface again.
     */
    val dismissedForActivityAt: Long = 0L,
)

/** One title that qualifies for the unfinished reminder card. */
data class UnfinishedTitle(
    val item: MediaItem,
    /** Last watch activity (history event, else updatedAt), clamped. */
    val lastActivityAt: Long,
    /** Whole days since [lastActivityAt]. */
    val daysSinceActivity: Int,
)

/**
 * "Not continued in over 3 weeks" rules (issue #600). The in-app card
 * uses this fixed 21-day threshold; the notification side stays with
 * the existing stale-watching scheduler and its configurable days, so
 * the two never duplicate each other.
 */
object UnfinishedReminderRules {
    const val DAY_MS = 86_400_000L
    const val THRESHOLD_DAYS = 21
    const val SNOOZE_DAYS = 7

    /** Only an unfinished, unmuted Watching title can be "unfinished". */
    fun isEligible(item: MediaItem): Boolean {
        if (item.status != WatchStatus.Watching || item.notificationsMuted) return false
        if (item.watchedEpisodes <= 0) return false
        val knownTotal = if (item.seasons.isNotEmpty()) {
            item.seasons.sumOf { it.totalEp.coerceAtLeast(0) }
        } else item.totalEp.coerceAtLeast(0)
        return knownTotal == 0 || item.watchedEpisodes < knownTotal
    }

    /**
     * Newest watch activity for [item]: latest history event, falling
     * back to [MediaItem.updatedAt]. Future timestamps clamp to [now]
     * (clock skew must not hide a stale title); null when unusable.
     */
    fun lastActivityAt(item: MediaItem, history: List<WatchEvent>, now: Long): Long? {
        // Future events are ignored, not clamped to now: clamping
        // hid a stale title for the full threshold (hunt10 M14).
        val latestEvent = history
            .asSequence()
            .filter { it.itemId == item.id && it.watchedAt in 1..now }
            .maxOfOrNull { it.watchedAt }
        val baseline = latestEvent ?: item.updatedAt.takeIf { it > 0L } ?: return null
        return minOf(baseline, now)
    }

    /**
     * True when the title has been untouched for strictly more than
     * [THRESHOLD_DAYS] days: exactly 21 days is not yet "over 3 weeks".
     */
    fun isUnfinished(
        item: MediaItem,
        history: List<WatchEvent>,
        now: Long,
        dismissal: UnfinishedDismissal? = null,
    ): Boolean {
        if (!isEligible(item)) return false
        val activity = lastActivityAt(item, history, now) ?: return false
        if (now - activity <= THRESHOLD_DAYS * DAY_MS) return false
        if (dismissal != null) {
            if (dismissal.snoozedUntil > now) return false
            // Suppress only while the exact dismissed activity
            // baseline is still the current one. If history trim
            // dropped that event, activity falls back below the
            // baseline and the title resurfaces instead of being
            // suppressed permanently (hunt10 M14); watching again
            // moves activity above it and also resurfaces.
            if (dismissal.dismissedForActivityAt == activity) return false
        }
        return true
    }

    /**
     * All qualifying titles, longest-paused first (then title, then id,
     * so the card order is stable across recompositions).
     */
    fun unfinished(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        now: Long,
        dismissals: Map<String, UnfinishedDismissal> = emptyMap(),
    ): List<UnfinishedTitle> = items
        .filter { isUnfinished(it, history, now, dismissals[it.id]) }
        .map { item ->
            val activity = lastActivityAt(item, history, now) ?: now
            UnfinishedTitle(
                item = item,
                lastActivityAt = activity,
                daysSinceActivity = ((now - activity) / DAY_MS)
                    .toInt().coerceAtLeast(0),
            )
        }
        .sortedWith(
            compareBy<UnfinishedTitle> { it.lastActivityAt }
                .thenBy { it.item.title.lowercase() }
                .thenBy { it.item.id }
        )
}
