package com.seriee.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** One ranked row of a [YearWrapped] recap (a title or a genre). */
data class WrappedRank(
    val label: String,
    /** Watches behind the rank: episodes for series, 1 per movie watch. */
    val watches: Int
)

/**
 * Aggregated "Wrapped" recap for one calendar year, derived purely from
 * retained watch history plus the current library (for durations, tags,
 * ratings and completion status). All fields are safe for an empty year.
 *
 * Retention honesty: history keeps at most [WatchHistoryRules.MAX_EVENTS]
 * events / [WatchHistoryRules.RETENTION_DAYS] days, so a past year can be
 * partial or missing entirely; [historyMayBeTruncated] flags when the cap
 * is saturated and the UI copy says so either way.
 */
data class YearWrapped(
    val year: Int,
    val episodes: Int = 0,
    val movies: Int = 0,
    val estimatedMinutes: Int = 0,
    val activeDays: Int = 0,
    val longestStreakDays: Int = 0,
    /** 1..12, or 0 when the year has no activity. */
    val busiestMonth: Int = 0,
    val busiestMonthWatches: Int = 0,
    val busiestDay: LocalDate? = null,
    val busiestDayWatches: Int = 0,
    val topTitles: List<WrappedRank> = emptyList(),
    val topGenres: List<WrappedRank> = emptyList(),
    /** Titles watched this year whose current status is Completed. */
    val completedTitles: Int = 0,
    /** Mean rating (1..5, one decimal) of rated titles watched this year. */
    val averageRating: Float = 0f,
    val ratedTitles: Int = 0,
    val eventCount: Int = 0,
    val historyMayBeTruncated: Boolean = false
) {
    val isEmpty: Boolean get() = eventCount == 0
}

/** Pure aggregation behind the yearly Wrapped recap (issue #398). */
object YearWrappedCalculator {
    const val TOP_LIMIT = 5

    /**
     * Years the picker offers, newest first: every year present in
     * retained history, plus the current year even before anything was
     * watched in it (so January still shows a Wrapped entry).
     */
    fun availableYears(
        history: List<WatchEvent>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Int> {
        val currentYear = Instant.ofEpochMilli(now).atZone(zone).year
        val years = history.mapNotNull { event -> localDate(event, zone)?.year }
            .toSortedSet(reverseOrder())
        years += currentYear
        return years.toList()
    }

    fun calculate(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        year: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): YearWrapped {
        val byId = items.associateBy { it.id }
        val dated = history.mapNotNull { event ->
            val date = localDate(event, zone) ?: return@mapNotNull null
            if (date.year != year) null else date to event
        }
        if (dated.isEmpty()) {
            return YearWrapped(
                year = year,
                historyMayBeTruncated = history.size >= WatchHistoryRules.MAX_EVENTS
            )
        }

        var episodes = 0L
        var movies = 0L
        var minutes = 0L
        val watchesByDay = HashMap<LocalDate, Long>()
        val watchesByMonth = LongArray(13)
        val watchesByItem = LinkedHashMap<String, Long>()
        val titleByItem = HashMap<String, String>()
        val titleSeenAtByItem = HashMap<String, Long>()

        dated.forEach { (date, event) ->
            val count = event.count.coerceAtLeast(1).toLong()
            val item = byId[event.itemId]
            if (event.type == MediaType.Movie) {
                movies += count
                minutes += count * (item?.episodeDurationMin?.takeIf { it > 0 }
                    ?: InsightsCalculator.MINUTES_PER_MOVIE)
            } else {
                episodes += count
                minutes += count * (item?.episodeDurationMin?.takeIf { it > 0 }
                    ?: InsightsCalculator.MINUTES_PER_EPISODE)
            }
            watchesByDay[date] = (watchesByDay[date] ?: 0L) + count
            watchesByMonth[date.monthValue] += count
            watchesByItem[event.itemId] = (watchesByItem[event.itemId] ?: 0L) + count
            // Prefer the live title (renames), fall back to the snapshot
            // so deleted titles still appear in their year's recap. Keep
            // the snapshot from the newest event: history arrives
            // newest-first, so an unconditional overwrite would end on
            // the oldest name.
            val snapshotTitle = item?.title?.takeIf { it.isNotBlank() } ?: event.title
            val seenAt = titleSeenAtByItem[event.itemId]
            if (seenAt == null || event.watchedAt > seenAt) {
                titleByItem[event.itemId] = snapshotTitle
                titleSeenAtByItem[event.itemId] = event.watchedAt
            }
        }

        val activeDays = watchesByDay.keys.sorted()
        var longestStreak = 1
        var streak = 1
        for (i in 1 until activeDays.size) {
            streak = if (activeDays[i] == activeDays[i - 1].plusDays(1)) streak + 1 else 1
            if (streak > longestStreak) longestStreak = streak
        }

        // Ties resolve to the earliest month/day so the recap is stable.
        var busiestMonth = 0
        var busiestMonthWatches = 0L
        for (month in 1..12) {
            if (watchesByMonth[month] > busiestMonthWatches) {
                busiestMonth = month
                busiestMonthWatches = watchesByMonth[month]
            }
        }
        val busiestDayEntry = watchesByDay.entries
            .sortedWith(compareByDescending<Map.Entry<LocalDate, Long>> { it.value }.thenBy { it.key })
            .firstOrNull()

        val topTitles = watchesByItem.entries
            .map { (id, watches) -> WrappedRank(titleByItem[id].orEmpty(), clampInt(watches)) }
            .filter { it.label.isNotBlank() }
            .sortedWith(
                compareByDescending<WrappedRank> { it.watches }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
            )
            .take(TOP_LIMIT)

        // Genres are tags; a title's watches count once per distinct tag.
        val genreWatches = LinkedHashMap<String, Pair<String, Long>>()
        watchesByItem.forEach { (id, watches) ->
            val item = byId[id] ?: return@forEach
            item.tags.map { it.trim() }.filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .forEach { tag ->
                    val key = tag.lowercase(Locale.ROOT)
                    val current = genreWatches[key]
                    genreWatches[key] =
                        if (current == null) tag to watches else current.first to current.second + watches
                }
        }
        val topGenres = genreWatches.values
            .map { (label, watches) -> WrappedRank(label, clampInt(watches)) }
            .sortedWith(
                compareByDescending<WrappedRank> { it.watches }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
            )
            .take(TOP_LIMIT)

        val watchedItems = watchesByItem.keys.mapNotNull { byId[it] }
        val ratings = watchedItems.map { it.rating }.filter { it in 1..5 }

        return YearWrapped(
            year = year,
            episodes = clampInt(episodes),
            movies = clampInt(movies),
            estimatedMinutes = clampInt(minutes),
            activeDays = activeDays.size,
            longestStreakDays = longestStreak,
            busiestMonth = busiestMonth,
            busiestMonthWatches = clampInt(busiestMonthWatches),
            busiestDay = busiestDayEntry?.key,
            busiestDayWatches = clampInt(busiestDayEntry?.value ?: 0L),
            topTitles = topTitles,
            topGenres = topGenres,
            completedTitles = watchedItems.count { it.status == WatchStatus.Completed },
            averageRating = if (ratings.isEmpty()) 0f
            else (ratings.sum().toFloat() / ratings.size * 10f).roundToInt() / 10f,
            ratedTitles = ratings.size,
            eventCount = dated.size,
            historyMayBeTruncated = history.size >= WatchHistoryRules.MAX_EVENTS
        )
    }

    private fun clampInt(value: Long): Int =
        value.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    /** Local date of [event], or null for absurd/crafted timestamps. */
    private fun localDate(event: WatchEvent, zone: ZoneId): LocalDate? =
        runCatching { Instant.ofEpochMilli(event.watchedAt).atZone(zone).toLocalDate() }
            .getOrNull()
            ?.takeIf { it.year in 1..9999 }
}
