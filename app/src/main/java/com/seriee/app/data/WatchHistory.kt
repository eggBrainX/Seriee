package com.seriee.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * A compact log of explicit watch actions.
 *
 * [title] and [type] are snapshots so the timeline survives a rename or a
 * delete. When the item still exists the UI shows its current title; the
 * snapshot is only the fallback.
 */
data class WatchEvent(
    val itemId: String,
    val title: String,
    val type: MediaType,
    val season: Int,
    val episode: Int,
    /** Episodes covered by this action: 1 for a normal +, the delta for a jump. */
    val count: Int = 1,
    val watchedAt: Long
)

/** One local day of watch history: the date plus its events, newest first. */
data class WatchDayGroup(
    val date: LocalDate,
    val events: List<WatchEvent>
)

/** Caps and retention for [WatchEvent] storage. Pure so it is JVM-testable. */
object WatchHistoryRules {
    const val MAX_EVENTS = 500
    const val RETENTION_DAYS = 365

    /**
     * How far ahead of the device clock a watch event may be dated before it
     * counts as corrupt/crafted rather than clock skew (issue #195). A
     * backup made on a device whose clock ran fast still restores; anything
     * further out is dropped at parse and by [trim], so future-dated events
     * cannot occupy the [MAX_EVENTS] cap or reach date formatters that throw
     * on absurd epoch values.
     */
    const val MAX_FUTURE_SKEW_MS = 7L * 86_400_000L

    /**
     * Drops duplicate (item, season, episode, watchedAt) tuples, keeping the
     * first occurrence. [trim] has always distinct-ed on append, but stored
     * history from an older version or an edited backup can still carry
     * duplicates into the UI, where the tuple doubles as the LazyColumn key
     * — a duplicate key crashes the full history view (#199). Every entry
     * point that does not pass through [trim] applies this instead.
     */
    fun dedupe(events: List<WatchEvent>): List<WatchEvent> =
        events.distinctBy(::eventKey)

    private data class EventKey(
        val itemId: String,
        val season: Int,
        val episode: Int,
        val watchedAt: Long
    )

    private fun eventKey(event: WatchEvent): EventKey =
        EventKey(event.itemId, event.season, event.episode, event.watchedAt)

    private fun normalizeTitle(title: String): String =
        title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private data class EpisodeRange(val start: Long, val end: Long)

    private data class GroupKey(val itemId: String, val type: MediaType, val season: Int)

    /** Episodes an event covers: [episode]'s jump logged the contiguous range ending at it. */
    private fun eventRange(event: WatchEvent): EpisodeRange {
        val end = event.episode.coerceAtLeast(1).toLong()
        val count = event.count.coerceAtLeast(1).toLong()
        return EpisodeRange(start = (end - count + 1).coerceAtLeast(1), end = end)
    }

    private fun mergeRanges(ranges: List<EpisodeRange>): List<EpisodeRange> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.sortedBy { it.start }
        val merged = ArrayList<EpisodeRange>(sorted.size)
        var current = sorted.first()
        for (index in 1 until sorted.size) {
            val next = sorted[index]
            current = if (next.start <= current.end + 1) {
                EpisodeRange(current.start, maxOf(current.end, next.end))
            } else {
                merged += current
                next
            }
        }
        merged += current
        return merged
    }

    private fun subtractRanges(range: EpisodeRange, covered: List<EpisodeRange>): List<EpisodeRange> {
        if (covered.isEmpty()) return listOf(range)
        val parts = ArrayList<EpisodeRange>()
        var cursor = range.start
        for (done in covered) {
            if (done.end < cursor) continue
            if (done.start > range.end) break
            if (done.start > cursor) {
                parts += EpisodeRange(cursor, minOf(range.end, done.start - 1))
            }
            if (done.end >= cursor) cursor = done.end + 1
            if (cursor > range.end) break
        }
        if (cursor <= range.end) parts += EpisodeRange(cursor, range.end)
        return parts
    }

    /**
     * Re-points history events whose [WatchEvent.itemId] no longer exists in
     * [items] at the item that now carries the same snapshot title and type
     * (the id is a random UUID, so deleting and re-adding a show orphans its
     * old events: the timeline lost the poster and tap-to-open). Only a
     * single unambiguous title match — current title or an alternate title,
     * compared case- and whitespace-insensitively — is adopted; a deleted
     * show or two same-named entries stay untouched.
     *
     * Remapped orphan events are also reconciled against the episodes the
     * current item's own events already cover (and against newer orphans),
     * so the same watch does not count twice in Insights totals after a
     * delete + re-add: fully covered events are dropped, partially covered
     * ones keep only their uncovered episode ranges. Coverage is episode
     * state, not watch count: the current item owns those episodes regardless
     * of which event is newer, and current-ID events — including genuine
     * rewatches — are never modified or removed.
     */
    fun reconcile(events: List<WatchEvent>, items: List<MediaItem>): List<WatchEvent> {
        if (events.isEmpty() || items.isEmpty()) return events
        val knownIds = items.mapTo(HashSet()) { it.id }
        val byTitle = HashMap<Pair<String, MediaType>, MutableList<MediaItem>>()
        for (item in items) {
            val keys = buildSet {
                add(normalizeTitle(item.title))
                item.altTitles.forEach { add(normalizeTitle(it)) }
            }
            for (key in keys) {
                if (key.isEmpty()) continue
                byTitle.getOrPut(key to item.type) { mutableListOf() }.add(item)
            }
        }
        var changed = false
        val resolved = ArrayList<WatchEvent>(events.size)
        val orphan = BooleanArray(events.size)
        for ((index, event) in events.withIndex()) {
            if (event.itemId in knownIds) {
                resolved += event
                continue
            }
            val matches = byTitle[normalizeTitle(event.title) to event.type]
                ?.distinctBy { it.id }
                .orEmpty()
            if (matches.size == 1) {
                resolved += event.copy(itemId = matches.single().id)
                orphan[index] = true
                changed = true
            } else {
                resolved += event
            }
        }
        if (!changed) return events

        val currentRanges = HashMap<GroupKey, MutableList<EpisodeRange>>()
        val orphansByGroup = HashMap<GroupKey, MutableList<Int>>()
        for (index in events.indices) {
            val event = resolved[index]
            val key = GroupKey(event.itemId, event.type, event.season)
            if (orphan[index]) {
                orphansByGroup.getOrPut(key) { mutableListOf() }.add(index)
            } else {
                currentRanges.getOrPut(key) { mutableListOf() }.add(eventRange(event))
            }
        }
        val replacements = arrayOfNulls<List<WatchEvent>>(events.size)
        for ((key, orphanIndices) in orphansByGroup) {
            var covered = mergeRanges(currentRanges[key].orEmpty())
            // Newest orphan first: if two stale ids logged the same episodes,
            // the newer event keeps them and the older one is trimmed away.
            // Ties keep the original event order so the outcome is stable.
            val newestFirst = orphanIndices.sortedWith(
                compareByDescending<Int> { resolved[it].watchedAt }.thenBy { it }
            )
            for (index in newestFirst) {
                val event = resolved[index]
                val range = eventRange(event)
                val remaining = subtractRanges(range, covered)
                covered = mergeRanges(covered + range)
                replacements[index] = remaining.map { part ->
                    event.copy(
                        episode = part.end.toInt(),
                        count = (part.end - part.start + 1).toInt()
                    )
                }
            }
        }
        val result = ArrayList<WatchEvent>(events.size)
        // Untouched events (current IDs, unmatched orphans) are preserved
        // exactly: only the remapped/trimmed events are deduplicated, and a
        // repaired event is dropped when an untouched event already owns its
        // history key. Deduping the whole list would delete genuine
        // current-ID rewatches that share a timestamp.
        val untouchedKeys = HashSet<EventKey>()
        for (index in events.indices) {
            if (!orphan[index]) untouchedKeys += eventKey(resolved[index])
        }
        val repairedKeys = HashSet<EventKey>()
        for (index in events.indices) {
            if (!orphan[index]) {
                result += resolved[index]
                continue
            }
            for (event in replacements[index].orEmpty()) {
                val key = eventKey(event)
                if (key in untouchedKeys || !repairedKeys.add(key)) continue
                result += event
            }
        }
        return result
    }

    fun trim(events: List<WatchEvent>, now: Long = System.currentTimeMillis()): List<WatchEvent> =
        trimOutcome(events, now).events

    /** [trim] result plus how many input events it dropped. */
    data class TrimOutcome(val events: List<WatchEvent>, val skipped: Int)

    /**
     * [trim] with the drop counted: events outside the retention window,
     * future-dated beyond clock skew, duplicates, and events past the
     * [MAX_EVENTS] cap all count as skipped, so a restore can report the
     * loss instead of silently shrinking the imported history.
     */
    fun trimOutcome(
        events: List<WatchEvent>,
        now: Long = System.currentTimeMillis(),
    ): TrimOutcome {
        val cutoff = now - RETENTION_DAYS * 86_400_000L
        val latest = now + MAX_FUTURE_SKEW_MS
        val kept = dedupe(
            events
                // A non-positive count is corrupt (crafted backup /
                // damaged row): kept, it amplified removeForJump —
                // taken went negative and remaining grew instead of
                // shrinking.
                .filter { it.count > 0 }
                .filter { it.watchedAt in cutoff..latest }
                .sortedByDescending { it.watchedAt }
        ).take(MAX_EVENTS)
        return TrimOutcome(kept, events.size - kept.size)
    }

    /**
     * Resolves the history after restoring a backup.
     *
     * A null [imported] history means the backup predates the history field:
     * it carries no opinion about history, so the current history is kept in
     * both replace and merge mode (the same policy an absent streak already
     * had). An explicitly present history — including an empty one — is
     * authoritative in replace mode and unioned in merge mode.
     */
    fun restore(
        current: List<WatchEvent>,
        imported: List<WatchEvent>?,
        replace: Boolean,
        now: Long = System.currentTimeMillis(),
    ): List<WatchEvent> = restoreOutcome(current, imported, replace, now).events

    /**
     * [restore] with the trim loss counted ([TrimOutcome.skipped]):
     * imported events dropped by the [MAX_EVENTS] cap / [RETENTION_DAYS]
     * retention (and duplicates) are reported, not silently vanished.
     * Callers surfacing a restore result should add this to their
     * skipped-malformed count.
     */
    fun restoreOutcome(
        current: List<WatchEvent>,
        imported: List<WatchEvent>?,
        replace: Boolean,
        now: Long = System.currentTimeMillis(),
    ): TrimOutcome {
        // No imported history: trimming the local list is routine
        // retention, not restore loss, so it is not reported as skipped.
        if (imported == null) return TrimOutcome(trim(current, now), skipped = 0)
        val outcome = trimOutcome(if (replace) imported else current + imported, now)
        // Report only imported events that did not survive: local events
        // evicted by the cap/retention are not malformed backup entries,
        // and counting them hid how much of the backup was actually lost
        // when a full local history crowded the imported one out.
        val kept = outcome.events
            .map { it.itemId to (it.season to (it.episode to it.watchedAt)) }
            .toSet()
        val importedLost = imported.count {
            (it.itemId to (it.season to (it.episode to it.watchedAt))) !in kept
        }
        return TrimOutcome(outcome.events, skipped = importedLost)
    }

    /** Appends an event and applies the usual trim/retention rules. */
    fun append(
        events: List<WatchEvent>,
        event: WatchEvent,
        now: Long = System.currentTimeMillis(),
    ): List<WatchEvent> = trim(events + event, now)

    /**
     * Groups [events] by local day in [zone] for the full history view:
     * newest day first, newest event first inside each day. The input does
     * not need to be pre-sorted.
     */
    fun groupByDay(
        events: List<WatchEvent>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<WatchDayGroup> = dedupe(events)
        .sortedByDescending { it.watchedAt }
        // Defence in depth (issue #195): parse bounds watchedAt, but an
        // event already in memory with an absurd timestamp (Long.MAX_VALUE
        // lands in year 292278994 — no throw, just nonsense) degrades to
        // "not shown" instead of heading the history list.
        .mapNotNull { event ->
            runCatching {
                Instant.ofEpochMilli(event.watchedAt).atZone(zone).toLocalDate()
            }.getOrNull()
                ?.takeIf { date -> date.year in 1..9999 }
                ?.let { date -> date to event }
        }
        .groupBy({ it.first }, { it.second })
        .entries
        .sortedByDescending { it.key }
        .map { (date, dayEvents) -> WatchDayGroup(date, dayEvents) }

    /**
     * Undoes one logged watch of [season]/[episode] for [itemId]: the most
     * recent matching event (the list is stored newest-first) loses one count,
     * or is removed when its count reaches zero. No match leaves the list
     * unchanged.
     */
    fun removeForDecrement(
        events: List<WatchEvent>,
        itemId: String,
        season: Int,
        episode: Int,
    ): List<WatchEvent> {
        val index = events.indexOfFirst {
            it.itemId == itemId && it.season == season && it.episode == episode
        }
        if (index < 0) return events
        val match = events[index]
        return if (match.count > 1) {
            events.mapIndexed { i, event ->
                if (i == index) event.copy(count = event.count - 1) else event
            }
        } else {
            events.filterIndexed { i, _ -> i != index }
        }
    }

    /**
     * Undoes [count] logged watches for [itemId] in [season], newest first:
     * the mirror of a backward progress jump, which un-logs as many counts
     * as the forward jump logged. Counts are taken across as many of the
     * item's recent events in that season as needed (a jump logged as one
     * multi-count event, or many single +1 events); other items and seasons
     * are untouched, and asking for more than was logged simply removes
     * everything that matches. Without this, jumping 0→10, back to 0 and
     * forward again would count the same episodes twice in weekly-goal and
     * Insights totals.
     */
    fun removeForJump(
        events: List<WatchEvent>,
        itemId: String,
        season: Int,
        count: Int,
    ): List<WatchEvent> {
        if (count <= 0) return events
        var remaining = count
        val kept = ArrayList<WatchEvent>(events.size)
        for (event in events) {
            if (event.count <= 0) continue // corrupt row: drop, never amplify
            if (remaining == 0 || event.itemId != itemId || event.season != season) {
                kept.add(event)
                continue
            }
            val taken = minOf(remaining, event.count)
            remaining -= taken
            if (event.count > taken) kept.add(event.copy(count = event.count - taken))
        }
        return kept
    }
}
