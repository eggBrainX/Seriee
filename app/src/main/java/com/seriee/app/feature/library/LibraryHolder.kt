package com.seriee.app.feature.library

import com.seriee.app.data.MediaItem
import com.seriee.app.data.applyVisibleOrder
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus

/**
 * Library-list operations extracted from SerieeViewModel (tech-stack
 * Task 4): pinning and adding a metadata result straight to the library.
 * Library state stays in the ViewModel core via the provider/commit
 * callbacks, at exactly the former mutation points.
 */
internal class LibraryHolder(
    private val itemsProvider: () -> List<MediaItem>,
    private val commitItems: (List<MediaItem>) -> Unit,
) {

    /**
     * Manual drag reorder (#440): [visibleOrderedIds] is the new order
     * of the titles visible in the current Progress/Library view;
     * hidden titles keep their slots. Commits through the normal path,
     * so Room gets position-only updates.
     */
    fun reorderVisible(visibleOrderedIds: List<String>) {
        val current = itemsProvider()
        val reordered = applyVisibleOrder(current, visibleOrderedIds)
        if (reordered != current) commitItems(reordered)
    }

    fun togglePin(id: String) {
        commitItems(itemsProvider().map {
            if (it.id == id) it.copy(pinned = !it.pinned, updatedAt = System.currentTimeMillis()) else it
        })
    }

    /** F5 (Discover): add a metadata result straight to the library as Plan to Watch / Coming Soon. */
    fun addFromMetadata(r: com.seriee.app.data.MetadataResult) {
        if (itemsProvider().any { it.source == r.source && it.sourceId == r.sourceId && r.sourceId.isNotBlank() }) return
        val seasons = r.seasonEpisodeCounts.mapIndexed { idx, total ->
            com.seriee.app.data.Season(
                number = r.seasonNumbers.getOrNull(idx)?.takeIf { it > 0 } ?: (idx + 1),
                currentEp = 0,
                totalEp = total.coerceAtLeast(1)
            )
        }
        val item = MediaItem(
            id = java.util.UUID.randomUUID().toString(),
            title = r.title,
            type = r.type,
            status = if (r.upcoming) WatchStatus.ComingSoon else WatchStatus.PlanToWatch,
            poster = r.posterUrl,
            description = r.description,
            source = r.source,
            sourceId = r.sourceId,
            tags = r.tags,
            altTitles = r.altTitles,
            seasons = seasons,
            totalEp = seasons.sumOf { it.totalEp }.coerceAtLeast(1),
            releaseDate = r.releaseSchedule().releaseDate,
            schedulePrecision = r.releaseSchedule().precision,
            releaseYear = r.releaseSchedule().year,
            releaseMonth = r.releaseSchedule().month,
            reminderEnabled = r.upcoming &&
                r.releaseSchedule().precision ==
                com.seriee.app.data.SchedulePrecision.Exact &&
                (r.releaseSchedule().releaseDate ?: 0L) >
                System.currentTimeMillis(),
            airing = r.airing,
            airingStarted = r.airingStarted,
            nextEpisode = r.nextEpisode,
            nextEpisodeSeason = r.nextEpisodeSeason,
            nextAirAt = r.nextAirAt,
            episodeDurationMin = r.episodeDurationMin
        )
        commitItems(itemsProvider() + item)
    }
}
