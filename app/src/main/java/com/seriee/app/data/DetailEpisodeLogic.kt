package com.seriee.app.data

/**
 * Pure helpers behind the redesigned detail sheet's single episode grid
 * (issue: detail redesign v2). Kept free of Compose/Android so the
 * next-episode, paging and attach-file rules are unit-testable.
 */

/** Episodes shown per range page in the detail episode grid. */
internal const val DETAIL_EPISODE_PAGE_SIZE = 50

/**
 * The next unwatched episode number in [season], or null when the season
 * is fully watched (or has no episodes). Unaired gating stays with the
 * caller, which knows the aired count.
 */
internal fun nextUnwatchedEpisode(season: Season): Int? {
    val next = season.currentEp + 1
    return if (next in 1..season.totalEp) next else null
}

/**
 * Range pages for the episode grid: 1–50, 51–100, … A season that fits
 * on one page yields a single range; an empty season yields none.
 */
internal fun episodeRangePages(
    totalEp: Int,
    pageSize: Int = DETAIL_EPISODE_PAGE_SIZE
): List<IntRange> {
    if (totalEp <= 0 || pageSize <= 0) return emptyList()
    return (1..totalEp step pageSize).map { first ->
        first..minOf(first + pageSize - 1, totalEp)
    }
}

/** Index of the range page containing [episode], clamped to the pages. */
internal fun episodePageIndexFor(
    episode: Int,
    totalEp: Int,
    pageSize: Int = DETAIL_EPISODE_PAGE_SIZE
): Int {
    val pages = episodeRangePages(totalEp, pageSize)
    if (pages.isEmpty()) return 0
    val idx = pages.indexOfFirst { episode in it }
    return if (idx >= 0) idx else pages.lastIndex
}

/**
 * Returns [item] with [uri]/[displayName] attached to one episode,
 * replacing any file already attached to that episode and leaving every
 * other season/episode untouched. Legacy single-season titles (no
 * explicit seasons list) are materialised through [MediaItem.effectiveSeasons]
 * so the attachment persists in the canonical seasons field. Attaching
 * to a season the title does not have is a no-op.
 */
internal fun attachEpisodeFile(
    item: MediaItem,
    seasonNo: Int,
    episodeNo: Int,
    uri: String,
    displayName: String
): MediaItem {
    if (uri.isBlank() || episodeNo < 1) return item
    val seasons = item.effectiveSeasons
    if (seasons.none { it.number == seasonNo }) return item
    val updated = seasons.map { season ->
        if (season.number != seasonNo) {
            season
        } else {
            val files = season.episodes.filter { it.number != episodeNo } +
                EpisodeFile(number = episodeNo, uri = uri, displayName = displayName)
            season.copy(episodes = files.sortedBy { it.number })
        }
    }
    return item.copy(seasons = updated)
}
