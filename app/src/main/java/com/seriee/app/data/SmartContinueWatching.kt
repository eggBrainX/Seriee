package com.seriee.app.data

/**
 * Smart Continue Watching ordering for the Progress screen (issue #394).
 *
 * Pure and deterministic: the same inputs always produce the same order,
 * so the ranking is unit-testable without a clock or a database. The
 * screen only applies it when the user opts in; the stored/manual order
 * is never rewritten.
 */

/** Why a title ranked where it did — shown as a small label on its card. */
enum class SmartReason {
    NewEpisode,
    WatchedToday,
    WatchedYesterday,
    KeepStreak,
    Pinned,
    AlmostDone,
    RecentlyWatched,
    None
}

/** One title with its smart-order score and the dominant reason for it. */
data class SmartRanked(
    val item: MediaItem,
    val score: Double,
    val reason: SmartReason
)

object SmartContinueWatching {

    private const val DAY_MS = 86_400_000.0

    // Signal weights. A fresh unwatched episode is the strongest "watch
    // this next" signal; pinning is an explicit user signal but must not
    // bury a brand-new episode of an unpinned show forever.
    private const val NEW_EPISODE_MAX = 100.0
    private const val NEW_EPISODE_DECAY_PER_DAY = 12.0
    private const val LAST_WATCHED_MAX = 60.0
    private const val LAST_WATCHED_DECAY_PER_DAY = 6.0
    private const val PINNED_BOOST = 40.0
    private const val STREAK_BOOST = 15.0
    private const val ALMOST_DONE_BOOST = 10.0

    /**
     * Ranks [items] for Continue Watching.
     *
     * @param lastWatchedAt newest watch-history timestamp per item id
     *   (absent = never watched through the app).
     * @param streakAtRisk true when a live streak exists but nothing has
     *   been watched today yet, or the weekly goal is still unmet — any
     *   watchable title then helps, so watchable titles get a boost.
     * @param now current time in epoch millis (injected for determinism).
     *
     * Ties keep the incoming (manual) order: the sort is stable and the
     * original index is the final tie-breaker.
     */
    fun rank(
        items: List<MediaItem>,
        lastWatchedAt: Map<String, Long>,
        streakAtRisk: Boolean,
        now: Long
    ): List<SmartRanked> =
        items.mapIndexed { index, item ->
            val scored = score(item, lastWatchedAt[item.id], streakAtRisk, now)
            Triple(index, scored.first, scored.second) to item
        }.sortedWith(
            compareByDescending<Pair<Triple<Int, Double, SmartReason>, MediaItem>> { it.first.second }
                .thenBy { it.first.first }
        ).map { (meta, item) -> SmartRanked(item, meta.second, meta.third) }

    /** Score + dominant reason for a single title. */
    fun score(
        item: MediaItem,
        lastWatchedAt: Long?,
        streakAtRisk: Boolean,
        now: Long
    ): Pair<Double, SmartReason> {
        var total = 0.0
        var bestPoints = 0.0
        var reason = SmartReason.None

        fun add(points: Double, candidate: SmartReason) {
            if (points <= 0.0) return
            total += points
            if (points > bestPoints) {
                bestPoints = points
                reason = candidate
            }
        }

        val watchable = item.status == WatchStatus.Watching ||
            item.status == WatchStatus.OnHold ||
            item.status == WatchStatus.PlanToWatch

        // Newly aired, still unwatched episode.
        val airedAt = item.lastAiredAt
        if (watchable && airedAt != null && airedAt <= now && hasUnwatchedAired(item)) {
            val ageDays = (now - airedAt) / DAY_MS
            add(
                (NEW_EPISODE_MAX - ageDays * NEW_EPISODE_DECAY_PER_DAY).coerceAtLeast(0.0),
                SmartReason.NewEpisode
            )
        }

        // Last watched recency, from watch history only — updatedAt also
        // moves on edits, which is not a watch signal.
        if (lastWatchedAt != null && lastWatchedAt <= now) {
            val ageDays = (now - lastWatchedAt) / DAY_MS
            val candidate = when {
                ageDays < 1.0 -> SmartReason.WatchedToday
                ageDays < 2.0 -> SmartReason.WatchedYesterday
                else -> SmartReason.RecentlyWatched
            }
            add(
                (LAST_WATCHED_MAX - ageDays * LAST_WATCHED_DECAY_PER_DAY).coerceAtLeast(0.0),
                candidate
            )
        }

        if (item.pinned) add(PINNED_BOOST, SmartReason.Pinned)

        // Streak/goal relevance: only titles that can actually be watched
        // right now help keep the streak or reach the goal.
        if (streakAtRisk && watchable && item.watchedEpisodes < item.totalEpisodes) {
            add(STREAK_BOOST, SmartReason.KeepStreak)
        }

        // Finishing nudge: one or two episodes left of a started title.
        val remaining = item.totalEpisodes - item.watchedEpisodes
        if (item.watchedEpisodes > 0 && remaining in 1..2 &&
            item.status == WatchStatus.Watching
        ) {
            add(ALMOST_DONE_BOOST, SmartReason.AlmostDone)
        }

        return total to reason
    }

    /**
     * Whether an aired episode is still unwatched. With per-season data
     * the aired season's own progress decides; otherwise the flat
     * counters do. Unknown aired episode number counts as unwatched
     * only while the title is unfinished.
     */
    internal fun hasUnwatchedAired(item: MediaItem): Boolean {
        val airedEpisode = item.lastAiredEpisode ?: return item.watchedEpisodes < item.totalEpisodes
        val airedSeason = item.lastAiredEpisodeSeason
        val season = if (airedSeason != null) {
            item.effectiveSeasons.firstOrNull { it.number == airedSeason }
        } else {
            null
        }
        return if (season != null) {
            season.currentEp < airedEpisode
        } else {
            item.watchedEpisodes < airedEpisode ||
                item.watchedEpisodes < item.totalEpisodes
        }
    }
}
