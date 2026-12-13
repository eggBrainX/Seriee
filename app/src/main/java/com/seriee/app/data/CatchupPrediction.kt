package com.seriee.app.data

import kotlin.math.ceil
import kotlin.math.max

/**
 * Catch-up prediction for airing titles (enhancement #30, issue #450).
 *
 * Pure logic, clock injected: from the user's recent watch pace for one
 * title, estimate when they reach the latest aired episode — accounting
 * for new episodes that keep landing while they watch. The estimate is
 * deliberately honest: too little history yields [State.InsufficientData]
 * (the UI shows nothing) and a pace that cannot outrun the release
 * cadence yields [State.NeverAtCurrentPace] instead of an invented date.
 */
object CatchupPrediction {

    enum class State { Predicted, NeverAtCurrentPace, InsufficientData }

    data class Prediction(
        val state: State,
        /** Aired-but-unwatched episodes right now. */
        val behindEpisodes: Int,
        /** Recent episodes watched per day for this title. */
        val pacePerDay: Double,
        /** Epoch millis of the estimated catch-up moment; null unless Predicted. */
        val predictedAt: Long?,
        /** Episodes of history the pace was derived from. */
        val sampleEpisodes: Int
    )

    private const val DAY_MS = 86_400_000.0
    private const val PACE_WINDOW_DAYS = 28.0
    private const val MIN_SAMPLE_EPISODES = 3
    private const val DEFAULT_INTERVAL_DAYS = 7.0

    /**
     * Prediction for [item], or null when it does not apply (movie, not
     * Watching, nothing aired yet / airing target unknown, or already
     * caught up).
     */
    fun predict(item: MediaItem, history: List<WatchEvent>, now: Long): Prediction? {
        if (item.type != MediaType.Series || item.status != WatchStatus.Watching) return null
        val aired = airedEpisodes(item, now) ?: return null
        val behind = aired - item.watchedEpisodes
        if (behind <= 0) return null

        val pace = recentPace(item.id, history, now)
            ?: return Prediction(State.InsufficientData, behind, 0.0, null, 0)
        val (pacePerDay, sample) = pace

        val nextAirAt = item.nextAirAt
        val stillReleasing = item.airing && nextAirAt != null && nextAirAt > now &&
            aired < item.totalEpisodes
        if (!stillReleasing) {
            val days = ceil(behind / pacePerDay)
            return Prediction(
                State.Predicted, behind, pacePerDay,
                now + (days * DAY_MS).toLong(), sample
            )
        }

        val intervalDays = releaseIntervalDays(item)
        if (pacePerDay <= 1.0 / intervalDays) {
            return Prediction(State.NeverAtCurrentPace, behind, pacePerDay, null, sample)
        }

        // Piecewise simulation: the backlog drains at the watch pace and
        // grows by one at each release, until the planned total is aired.
        var elapsedDays = 0.0
        var remaining = behind.toDouble()
        var releasesLeft = item.totalEpisodes - aired
        var untilRelease = (nextAirAt - now) / DAY_MS
        while (true) {
            val daysToFinish = remaining / pacePerDay
            if (releasesLeft <= 0 || daysToFinish <= untilRelease) {
                elapsedDays += daysToFinish
                break
            }
            remaining -= pacePerDay * untilRelease
            elapsedDays += untilRelease
            remaining += 1.0
            releasesLeft--
            untilRelease = intervalDays
        }
        return Prediction(
            State.Predicted, behind, pacePerDay,
            now + (ceil(elapsedDays) * DAY_MS).toLong(), sample
        )
    }

    /** Cumulative aired episode count across seasons, null when unknown. */
    internal fun airedEpisodes(item: MediaItem, now: Long): Int? {
        fun cumulative(season: Int?, episode: Int?): Int? {
            if (season == null || episode == null || episode < 1) return null
            val prior = item.effectiveSeasons
                .filter { it.number < season }
                .sumOf { it.totalEp.coerceAtLeast(0) }
            return (prior + episode).coerceAtMost(item.totalEpisodes)
        }
        cumulative(item.lastAiredEpisodeSeason, item.lastAiredEpisode)?.let { aired ->
            // A next episode whose air time already passed has aired too,
            // even if the last-aired fields lag behind the refresh.
            val next = cumulative(item.nextEpisodeSeason, item.nextEpisode)
            val nextAired = if (next != null && item.nextAirAt != null && item.nextAirAt <= now) next else 0
            return max(aired, nextAired)
        }
        cumulative(item.nextEpisodeSeason, item.nextEpisode)?.let { next ->
            return if (item.nextAirAt != null && item.nextAirAt <= now) next else next - 1
        }
        // No airing fields: a finished show's target is its total; an
        // airing show without schedule data has no honest target.
        return if (item.airing) null else item.totalEpisodes
    }

    /** Release cadence in days, inferred from last/next air when sane. */
    internal fun releaseIntervalDays(item: MediaItem): Double {
        val last = item.lastAiredAt
        val next = item.nextAirAt
        if (last != null && next != null && next > last) {
            val days = (next - last) / DAY_MS
            if (days in 1.0..21.0) return days
        }
        return DEFAULT_INTERVAL_DAYS
    }

    /**
     * Episodes/day over the last [PACE_WINDOW_DAYS] days for one title.
     * The denominator is the observed span clamped to at least 3 days so
     * a single binge evening does not read as an unsustainable pace.
     * Null when fewer than [MIN_SAMPLE_EPISODES] episodes are on record.
     */
    internal fun recentPace(itemId: String, history: List<WatchEvent>, now: Long): Pair<Double, Int>? {
        val cutoff = now - (PACE_WINDOW_DAYS * DAY_MS).toLong()
        val events = history.filter {
            it.itemId == itemId && it.count > 0 && it.watchedAt in cutoff..now
        }
        val episodes = events.sumOf { it.count }
        if (episodes < MIN_SAMPLE_EPISODES) return null
        val first = events.minOf { it.watchedAt }
        val spanDays = ((now - first) / DAY_MS + 1.0).coerceIn(3.0, PACE_WINDOW_DAYS)
        return (episodes / spanDays) to episodes
    }
}
