package com.seriee.app.data

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Aggregation behind the two round-3 share templates (issue #424):
 * "Just finished" and "Top 5 this month". Pure and clock-injected so the
 * ranking rules are unit-testable without Android.
 */

/** The most recently completed title, ready for the Just finished card. */
data class JustFinished(
    val item: MediaItem,
    /** When it was finished: latest watch event, else the item's updatedAt. */
    val finishedAt: Long
)

/** One row of the Top 5 this month card. */
data class MonthlyTopTitle(
    val itemId: String,
    val title: String,
    val type: MediaType,
    /** Episodes (or movie watches) logged inside the month. */
    val watchedCount: Int,
    val lastWatchedAt: Long,
    /** Current library rating, 0 when unrated or the title was deleted. */
    val rating: Int
)

object ShareTemplates {

    /**
     * The completed title finished most recently, or null when nothing is
     * completed yet. The finish time is the title's latest watch event;
     * titles completed before history existed fall back to [MediaItem.updatedAt].
     * Future-dated events beyond the history skew allowance are ignored so a
     * crafted backup cannot pin a title as "just finished" forever.
     */
    fun justFinished(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        now: Long = System.currentTimeMillis()
    ): JustFinished? {
        val latestEvent = HashMap<String, Long>()
        for (event in history) {
            if (event.watchedAt > now + WatchHistoryRules.MAX_FUTURE_SKEW_MS) continue
            val current = latestEvent[event.itemId]
            if (current == null || event.watchedAt > current) {
                latestEvent[event.itemId] = event.watchedAt
            }
        }
        return items
            .filter { it.status == WatchStatus.Completed }
            .map { item -> JustFinished(item, latestEvent[item.id] ?: item.updatedAt) }
            .maxWithOrNull(
                compareBy<JustFinished> { it.finishedAt }
                    .thenBy { it.item.updatedAt }
                    .thenBy { it.item.title.lowercase() }
            )
    }

    /**
     * The [limit] most-watched titles in the calendar month containing [now]
     * (device zone), ranked by episodes watched, then most recent watch,
     * then title. Deleted titles still rank from their history snapshot.
     * An empty list means nothing was watched this month.
     */
    fun topThisMonth(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        limit: Int = 5
    ): List<MonthlyTopTitle> {
        val month = YearMonth.from(Instant.ofEpochMilli(now).atZone(zone))
        val byId = items.associateBy { it.id }
        val counts = HashMap<String, Int>()
        val lastWatched = HashMap<String, Long>()
        val snapshots = HashMap<String, WatchEvent>()
        for (event in WatchHistoryRules.dedupe(history)) {
            val eventMonth = runCatching {
                YearMonth.from(Instant.ofEpochMilli(event.watchedAt).atZone(zone))
            }.getOrNull() ?: continue
            if (eventMonth != month) continue
            counts[event.itemId] = (counts[event.itemId] ?: 0) + event.count.coerceAtLeast(1)
            val last = lastWatched[event.itemId]
            if (last == null || event.watchedAt > last) {
                lastWatched[event.itemId] = event.watchedAt
                snapshots[event.itemId] = event
            }
        }
        return counts.entries
            .map { (itemId, count) ->
                val item = byId[itemId]
                val snapshot = snapshots.getValue(itemId)
                MonthlyTopTitle(
                    itemId = itemId,
                    title = item?.title ?: snapshot.title,
                    type = item?.type ?: snapshot.type,
                    watchedCount = count,
                    lastWatchedAt = lastWatched.getValue(itemId),
                    rating = item?.rating ?: 0
                )
            }
            .sortedWith(
                compareByDescending<MonthlyTopTitle> { it.watchedCount }
                    .thenByDescending { it.lastWatchedAt }
                    .thenBy { it.title.lowercase() }
            )
            .take(limit.coerceAtLeast(0))
    }
}
