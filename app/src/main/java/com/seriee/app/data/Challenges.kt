package com.seriee.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * Monthly challenges and the badge collection derived from them
 * (issue #416).
 *
 * Everything is computed from the retained watch history plus the
 * current library — nothing extra is persisted. That keeps the feature
 * honest about its limits: history keeps at most
 * [WatchHistoryRules.MAX_EVENTS] events / [WatchHistoryRules.RETENTION_DAYS]
 * days, so a badge earned in a month whose events have since been
 * trimmed disappears from the collection. The UI says so.
 *
 * Challenges reset every calendar month (device zone): progress only
 * counts events inside the month, so a new month starts from zero
 * without any stored state to roll over.
 */
enum class ChallengeId(val target: Int) {
    FinishSeason(1),
    NewGenre(1),
    Streak7(7),
    Rate5(5),
    MovieNight(2),
    Episodes30(30),
    ActiveDays10(10)
}

/** Progress of one challenge inside one month. */
data class ChallengeProgress(
    val id: ChallengeId,
    val current: Int,
    val target: Int
) {
    val done: Boolean get() = current >= target
    val fraction: Float
        get() = if (target <= 0) 1f else (current.toFloat() / target).coerceIn(0f, 1f)
}

/** A badge: [id] completed in [month]. */
data class EarnedBadge(
    val id: ChallengeId,
    val month: YearMonth
)

object Challenges {

    /**
     * Progress for every challenge in [month], in declaration order.
     *
     * Notes on the proxies history forces on us:
     * - FinishSeason counts a season that is complete in the library
     *   today and has a watch event this month reaching its final
     *   episode. Rewatching the finale of an already-finished season
     *   therefore also counts; history alone cannot prove when the
     *   season was first finished.
     * - Rate5 counts distinct titles rated 1..5 that were watched this
     *   month, because ratings carry no timestamp of their own.
     * - NewGenre compares tags of titles watched this month against
     *   tags of titles watched in earlier retained history.
     */
    fun progressForMonth(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        month: YearMonth,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<ChallengeProgress> {
        val byId = items.associateBy { it.id }
        val dated = history.mapNotNull { event ->
            val date = runCatching {
                Instant.ofEpochMilli(event.watchedAt).atZone(zone).toLocalDate()
            }.getOrNull()?.takeIf { it.year in 1..9999 } ?: return@mapNotNull null
            date to event
        }
        val inMonth = dated.filter { YearMonth.from(it.first) == month }
        val beforeMonth = dated.filter { YearMonth.from(it.first) < month }

        val finishedSeasons = inMonth
            .filter { it.second.type == MediaType.Series }
            .mapNotNull { (_, event) ->
                val item = byId[event.itemId] ?: return@mapNotNull null
                val season = item.effectiveSeasons
                    .firstOrNull { it.number.coerceAtLeast(1) == event.season.coerceAtLeast(1) }
                    ?: return@mapNotNull null
                // Unknown total (0, airing season) is not a 1-episode
                // season: episode 1 must not count as finishing it.
                if (season.totalEp <= 0) return@mapNotNull null
                val total = season.totalEp
                if (season.currentEp >= total && event.episode >= total) {
                    event.itemId to event.season
                } else null
            }
            .distinct().size

        fun tagsOf(events: List<Pair<LocalDate, WatchEvent>>): Set<String> =
            events.flatMap { (_, event) -> byId[event.itemId]?.tags.orEmpty() }
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .toSet()
        val newGenres = (tagsOf(inMonth) - tagsOf(beforeMonth)).size

        val watchDays = inMonth.map { it.first }.distinct().sorted()
        var longestStreak = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in watchDays) {
            run = if (previous != null && day == previous.plusDays(1)) run + 1 else 1
            if (run > longestStreak) longestStreak = run
            previous = day
        }

        // A streak run crossing the month boundary reaches the target in
        // the later month, not the one it started in: credit the month
        // where the run hits the target (the in-month segment alone
        // could never reach 7 on either side of the boundary).
        var creditedStreak = 0
        run = 0
        previous = null
        for (day in dated.map { it.first }.distinct().sorted()) {
            run = if (previous != null && day == previous.plusDays(1)) run + 1 else 1
            if (run == ChallengeId.Streak7.target && YearMonth.from(day) == month) {
                creditedStreak = run
            }
            previous = day
        }
        if (creditedStreak > longestStreak) longestStreak = creditedStreak

        val ratedWatched = inMonth
            .map { it.second.itemId }
            .distinct()
            .count { id -> (byId[id]?.rating ?: 0) in 1..5 }

        val movies = inMonth
            .filter { it.second.type == MediaType.Movie }
            .map { it.second.itemId }
            .distinct().size

        val episodes = inMonth
            .filter { it.second.type == MediaType.Series }
            .sumOf { it.second.count.coerceAtLeast(0) }

        val values = mapOf(
            ChallengeId.FinishSeason to finishedSeasons,
            ChallengeId.NewGenre to newGenres,
            ChallengeId.Streak7 to longestStreak,
            ChallengeId.Rate5 to ratedWatched,
            ChallengeId.MovieNight to movies,
            ChallengeId.Episodes30 to episodes,
            ChallengeId.ActiveDays10 to watchDays.size
        )
        return ChallengeId.entries.map { id ->
            ChallengeProgress(id, values[id] ?: 0, id.target)
        }
    }

    /**
     * Every badge derivable from retained history: each month present
     * in [history] (plus [currentMonth], so a badge earned this month
     * shows even before any older event exists) is evaluated, newest
     * month first, declaration order inside a month.
     */
    fun earnedBadges(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        currentMonth: YearMonth,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<EarnedBadge> {
        val months = history
            .mapNotNull { event ->
                runCatching {
                    YearMonth.from(Instant.ofEpochMilli(event.watchedAt).atZone(zone))
                }.getOrNull()?.takeIf { it.year in 1..9999 }
            }
            .toSet() + currentMonth
        return months
            .filter { it <= currentMonth }
            .sortedDescending()
            .flatMap { month ->
                progressForMonth(items, history, month, zone)
                    .filter { it.done }
                    .map { EarnedBadge(it.id, month) }
            }
    }
}
