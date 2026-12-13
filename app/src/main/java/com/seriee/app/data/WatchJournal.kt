package com.seriee.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Watch journal (issue #414): one day-grouped timeline merging watch
 * events with the per-episode notes/ratings and per-season ratings that
 * otherwise only live inside each title's detail sheet.
 *
 * Notes and ratings carry no timestamp of their own, so an entry is
 * dated by the newest matching watch event (same episode, or same
 * season for a season rating) when one exists, falling back to the
 * title's [MediaItem.updatedAt]. A watch event that dates a note/rating
 * entry is folded into it instead of appearing twice.
 *
 * Pure logic, JVM-testable; the UI only renders and shares.
 */
enum class JournalFilter { All, Notes, Ratings, Watched }

data class JournalEntry(
    val key: String,
    val itemId: String,
    val title: String,
    val poster: String,
    val type: MediaType,
    val season: Int?,
    val episode: Int?,
    val note: String = "",
    val rating: Int = 0,
    /** Episodes covered when this entry is (or folds in) a watch event. */
    val watchedCount: Int = 0,
    val at: Long
) {
    val hasNote: Boolean get() = note.isNotBlank()
    val hasRating: Boolean get() = rating in 1..5
    val isWatched: Boolean get() = watchedCount > 0

    fun matches(filter: JournalFilter): Boolean = when (filter) {
        JournalFilter.All -> true
        JournalFilter.Notes -> hasNote
        JournalFilter.Ratings -> hasRating
        JournalFilter.Watched -> isWatched
    }
}

data class JournalDayGroup(
    val date: LocalDate,
    val entries: List<JournalEntry>
)

object WatchJournal {

    fun build(items: List<MediaItem>, history: List<WatchEvent>): List<JournalEntry> {
        val events = WatchHistoryRules.dedupe(history)
        val byId = items.associateBy { it.id }
        val consumed = mutableSetOf<WatchEvent>()
        val entries = mutableListOf<JournalEntry>()

        for (item in items) {
            val itemEvents = events.filter { it.itemId == item.id }
            val episodeKeys = (item.episodeNotes.keys + item.episodeRatings.keys)
                .mapNotNull { key -> parseEpisodeKey(key)?.let { key to it } }
                .distinctBy { it.second }
            for ((_, se) in episodeKeys) {
                val (season, episode) = se
                val note = item.episodeNotes[episodeKey(season, episode)]?.trim().orEmpty()
                val rating = item.episodeRatings[episodeKey(season, episode)] ?: 0
                if (note.isBlank() && rating !in 1..5) continue
                val match = itemEvents
                    .filter { it.season == season && it.episode == episode }
                    .maxByOrNull { it.watchedAt }
                if (match != null) consumed += match
                entries += JournalEntry(
                    key = "ep-${item.id}-$season-$episode",
                    itemId = item.id,
                    title = item.title,
                    poster = item.poster,
                    type = item.type,
                    season = season,
                    episode = episode,
                    note = note,
                    rating = rating,
                    watchedCount = match?.count ?: 0,
                    at = match?.watchedAt ?: item.updatedAt
                )
            }
            for ((key, rating) in item.seasonRatings) {
                val season = parseSeasonKey(key) ?: continue
                if (rating !in 1..5) continue
                // Episode entries already cover S{season}E{n}; a season
                // rating is its own diary line, dated by the season's
                // newest watch event without consuming it.
                val match = itemEvents
                    .filter { it.season == season }
                    .maxByOrNull { it.watchedAt }
                entries += JournalEntry(
                    key = "season-${item.id}-$season",
                    itemId = item.id,
                    title = item.title,
                    poster = item.poster,
                    type = item.type,
                    season = season,
                    episode = null,
                    rating = rating,
                    at = match?.watchedAt ?: item.updatedAt
                )
            }
        }

        for (event in events) {
            if (event in consumed) continue
            val item = byId[event.itemId]
            entries += JournalEntry(
                key = "watch-${event.itemId}-${event.season}-${event.episode}-${event.watchedAt}",
                itemId = event.itemId,
                title = item?.title ?: event.title,
                poster = item?.poster ?: "",
                type = event.type,
                season = event.season,
                episode = event.episode,
                watchedCount = event.count,
                at = event.watchedAt
            )
        }

        return entries.sortedWith(
            compareByDescending<JournalEntry> { it.at }
                .thenBy { it.title.lowercase(Locale.ROOT) }
                .thenBy { it.key }
        )
    }

    /** Title/note search (case-insensitive) plus the kind filter. */
    fun filter(
        entries: List<JournalEntry>,
        query: String,
        filter: JournalFilter
    ): List<JournalEntry> {
        val needle = query.trim().lowercase(Locale.ROOT)
        return entries.filter { entry ->
            entry.matches(filter) && (needle.isEmpty() ||
                entry.title.lowercase(Locale.ROOT).contains(needle) ||
                entry.note.lowercase(Locale.ROOT).contains(needle))
        }
    }

    /** Newest day first, newest entry first inside each day. */
    fun groupByDay(
        entries: List<JournalEntry>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<JournalDayGroup> = entries
        .mapNotNull { entry ->
            runCatching { Instant.ofEpochMilli(entry.at).atZone(zone).toLocalDate() }
                .getOrNull()
                ?.takeIf { it.year in 1..9999 }
                ?.let { it to entry }
        }
        .groupBy({ it.first }, { it.second })
        .entries
        .sortedByDescending { it.key }
        .map { (date, dayEntries) ->
            JournalDayGroup(date, dayEntries.sortedByDescending { it.at })
        }

    fun stars(rating: Int): String =
        "★".repeat(rating.coerceIn(0, 5)) + "☆".repeat(5 - rating.coerceIn(0, 5))

    private fun escapeMarkdown(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("`", "\\`")
        .replace("*", "\\*")
        .replace("_", "\\_")
        .replace("[", "\\[")
        .replace("]", "\\]")
        .replace("\r\n", "\n")

    /**
     * Markdown diary export of [entries] (already filtered by the UI),
     * grouped by local day. [labels] keeps the export in the user's
     * language without this pure builder touching Android resources.
     */
    fun toMarkdown(
        entries: List<JournalEntry>,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.ENGLISH,
        heading: String = "Seriee Watch Journal",
        watchedLabel: (Int) -> String = { count -> "Watched $count episode(s)" },
        seasonLabel: (Int) -> String = { season -> "Season $season" },
        movieLabel: String = "Movie"
    ): String {
        val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)
        val out = StringBuilder()
        out.append("# ").append(heading).append("\n")
        for (group in groupByDay(entries, zone)) {
            out.append("\n## ").append(dayFormat.format(group.date)).append("\n\n")
            for (entry in group.entries) {
                out.append("- **").append(escapeMarkdown(entry.title)).append("**")
                when {
                    entry.type == MediaType.Movie -> out.append(" · ").append(movieLabel)
                    entry.episode != null ->
                        out.append(" · S").append(entry.season).append('E').append(entry.episode)
                    entry.season != null ->
                        out.append(" · ").append(seasonLabel(entry.season))
                }
                if (entry.hasRating) out.append(" · ").append(stars(entry.rating))
                if (entry.isWatched && !entry.hasNote && !entry.hasRating) {
                    out.append(" · ").append(watchedLabel(entry.watchedCount))
                }
                out.append('\n')
                if (entry.hasNote) {
                    for (line in escapeMarkdown(entry.note).lines()) {
                        out.append("  > ").append(line).append('\n')
                    }
                }
            }
        }
        return out.toString().trimEnd() + "\n"
    }
}
