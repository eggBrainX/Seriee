package com.seriee.app.data

/** Result of advancing an item by one episode, including the episode that was logged. */
data class EpisodeIncrement(
    val item: MediaItem,
    val season: Int,
    val episode: Int,
)

/** Result of taking back one episode, including the episode that was un-watched. */
data class EpisodeDecrement(
    val item: MediaItem,
    val season: Int,
    val episode: Int,
)

/**
 * Single source of truth for "watch one more episode" behaviour.
 *
 * Both the in-app `+` button and the home-screen widget use this so progress,
 * completion state and the legacy (seasons-less) data shape stay identical.
 */
object EpisodeProgressRules {

    /**
     * Status after a manual progress change (issue #370): finishing
     * everything completes the title; any progress at all means the user
     * has started (or resumed) it, so Plan to Watch / Coming Soon /
     * On Hold / Dropped become Watching instead of carrying progress
     * under a not-started status. Dropping back to zero keeps the
     * current status — un-watching does not un-plan a title.
     */
    fun statusAfterProgress(current: WatchStatus, watched: Int, total: Int): WatchStatus = when {
        total > 0 && watched >= total -> WatchStatus.Completed
        watched > 0 && current != WatchStatus.Watching -> WatchStatus.Watching
        else -> current
    }

    /** True when [item] has at least one episode left to watch. */
    fun canIncrement(item: MediaItem, now: Long = System.currentTimeMillis()): Boolean = when {
        item.type == MediaType.Movie -> item.currentEp < 1
        // Progressive reveal: only aired episodes can be advanced into.
        item.seasons.isNotEmpty() -> item.effectiveSeasons.any {
            it.currentEp < OngoingSeasonRules.airedCount(item, it, now)
        }
        else -> item.currentEp < item.totalEp
    }

    /**
     * Returns the updated item plus the season/episode that was watched, or null
     * when there is nothing left to advance.
     */
    fun increment(item: MediaItem, now: Long = System.currentTimeMillis()): EpisodeIncrement? {
        if (item.type == MediaType.Movie) {
            if (item.currentEp >= 1) return null
            return EpisodeIncrement(
                item = item.copy(
                    currentEp = 1,
                    totalEp = 1,
                    status = WatchStatus.Completed,
                    updatedAt = now,
                ),
                season = item.season,
                episode = 1,
            )
        }

        if (item.seasons.isNotEmpty()) {
            // Defensive normalization (issue #193): active-season selection
            // is by season number, never by stored list position.
            val seasons = normalizeSeasons(item.seasons)
            val index = seasons.indexOfFirst { it.currentEp < OngoingSeasonRules.airedCount(item, it, now) }
            if (index < 0) return null
            val newSeasons = seasons.mapIndexed { i, season ->
                if (i == index) season.copy(currentEp = (season.currentEp + 1).coerceAtMost(season.totalEp)) else season
            }
            val watched = newSeasons.sumOf { it.currentEp }
            val total = newSeasons.sumOf { it.totalEp }
            val activeSeason = newSeasons.firstOrNull { it.currentEp < it.totalEp } ?: newSeasons.last()
            val incremented = newSeasons[index]
            return EpisodeIncrement(
                item = item.copy(
                    seasons = newSeasons,
                    season = activeSeason.number,
                    currentEp = watched,
                    totalEp = total.coerceAtLeast(1),
                    status = statusAfterProgress(item.status, watched, total),
                    updatedAt = now,
                ),
                season = incremented.number,
                episode = incremented.currentEp,
            )
        }

        if (item.currentEp >= item.totalEp) return null
        val next = item.currentEp + 1
        return EpisodeIncrement(
            item = item.copy(
                currentEp = next,
                status = statusAfterProgress(item.status, next, item.totalEp),
                updatedAt = now,
            ),
            season = item.season,
            episode = next,
        )
    }

    /** True when [item] has at least one watched episode that can be taken back. */
    fun canDecrement(item: MediaItem): Boolean = when {
        item.type == MediaType.Movie -> item.currentEp >= 1
        item.seasons.isNotEmpty() -> item.seasons.any { it.currentEp > 0 }
        else -> item.currentEp > 0
    }

    /**
     * Exact mirror of [increment]: returns the updated item plus the
     * season/episode that was un-watched, or null when nothing was watched.
     * A completed item that drops below its total becomes Watching again.
     */
    fun decrement(item: MediaItem, now: Long = System.currentTimeMillis()): EpisodeDecrement? {
        if (item.type == MediaType.Movie) {
            if (item.currentEp < 1) return null
            return EpisodeDecrement(
                item = item.copy(
                    currentEp = 0,
                    status = if (item.status == WatchStatus.Completed) WatchStatus.Watching else item.status,
                    updatedAt = now,
                ),
                season = item.season,
                episode = 1,
            )
        }

        if (item.seasons.isNotEmpty()) {
            val seasons = normalizeSeasons(item.seasons)
            val index = seasons.indexOfLast { it.currentEp > 0 }
            if (index < 0) return null
            val newSeasons = seasons.mapIndexed { i, season ->
                if (i == index) season.copy(currentEp = (season.currentEp - 1).coerceAtLeast(0)) else season
            }
            val watched = newSeasons.sumOf { it.currentEp }
            val total = newSeasons.sumOf { it.totalEp }
            val activeSeason = newSeasons.firstOrNull { it.currentEp < it.totalEp } ?: newSeasons.last()
            val decremented = newSeasons[index]
            return EpisodeDecrement(
                item = item.copy(
                    seasons = newSeasons,
                    season = activeSeason.number,
                    currentEp = watched,
                    totalEp = total.coerceAtLeast(1),
                    status = statusAfterProgress(item.status, watched, total),
                    updatedAt = now,
                ),
                season = decremented.number,
                episode = decremented.currentEp + 1,
            )
        }

        if (item.currentEp <= 0) return null
        val next = item.currentEp - 1
        return EpisodeDecrement(
            item = item.copy(
                currentEp = next,
                status = statusAfterProgress(item.status, next, item.totalEp),
                updatedAt = now,
            ),
            season = item.season,
            episode = item.currentEp,
        )
    }
}
