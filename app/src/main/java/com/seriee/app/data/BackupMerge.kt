package com.seriee.app.data

/**
 * Field-wise merge for a merge-restore (issue #292).
 *
 * The old merge put imported items first and only appended local items
 * whose ID was absent, so restoring an older backup over a same-ID title
 * replaced the local copy wholesale: newer local progress, rating, notes
 * and poster regressed to the backup. Here a same-ID pair is merged:
 *
 * - progress is the furthest either side reached (per season and flat),
 * - scalar fields come from the side with the newer [MediaItem.updatedAt]
 *   (ties keep the local copy), with blank/zero values falling back to
 *   the other side so a merge never erases data,
 * - tags, lists, alt titles, episode files and per-episode/season
 *   ratings and notes are unioned (newer side wins per key),
 * - airing fields come from the side checked most recently,
 * - source linkage trust follows the side that provided the linkage, so
 *   an untrusted backup linkage stays untrusted (#173) while a locally
 *   confirmed identical linkage keeps its trust.
 *
 * Order matches the old merge: imported order first, local-only titles
 * appended in local order.
 */
internal fun mergeBackupItems(
    local: List<MediaItem>,
    imported: List<MediaItem>
): List<MediaItem> {
    val localById = local.associateBy { it.id }
    val importedIds = imported.map { it.id }.toSet()
    val merged = imported.map { item ->
        val existing = localById[item.id]
        if (existing == null) item else mergeBackupItem(existing, item)
    }
    return merged + local.filterNot { it.id in importedIds }
}

internal fun mergeBackupItem(local: MediaItem, imported: MediaItem): MediaItem {
    // Newer copy provides scalar fields; ties keep local so restoring the
    // same backup twice is a no-op instead of a flip-flop.
    val newer = if (imported.updatedAt > local.updatedAt) imported else local
    val older = if (newer === local) imported else local

    val seasons = mergeSeasons(local.effectiveSeasonsOrEmpty(), imported.effectiveSeasonsOrEmpty())
    val currentEp = maxOf(local.currentEp, imported.currentEp)
    val totalEp = maxOf(local.totalEp, imported.totalEp)

    val airingSide = if (imported.airingCheckedAt > local.airingCheckedAt) imported else local

    // Linkage trust follows whoever provided the source/id pair.
    val linkageSide = when {
        newer.sourceId.isNotBlank() -> newer
        older.sourceId.isNotBlank() -> older
        else -> newer
    }
    val sameLinkage = local.source.equals(imported.source, ignoreCase = true) &&
        local.sourceId == imported.sourceId && local.sourceId.isNotBlank()

    val merged = newer.copy(
        poster = newer.poster.ifBlank { older.poster },
        currentEp = currentEp,
        totalEp = totalEp,
        pinned = local.pinned || imported.pinned,
        streamUrl = newer.streamUrl.ifBlank { older.streamUrl },
        videoPath = newer.videoPath.ifBlank { older.videoPath },
        videoUri = newer.videoUri.ifBlank { older.videoUri },
        releaseDate = newer.releaseDate ?: older.releaseDate,
        tags = unionStrings(local.tags, imported.tags),
        rating = if (newer.rating != 0) newer.rating else older.rating,
        updatedAt = maxOf(local.updatedAt, imported.updatedAt),
        seasons = seasons,
        description = newer.description.ifBlank { older.description },
        source = linkageSide.source,
        sourceId = linkageSide.sourceId,
        // Identical linkage confirmed in-app keeps its trust; anything
        // arriving only from the backup stays untrusted (#173).
        sourceTrusted = if (sameLinkage) local.sourceTrusted else linkageSide.sourceTrusted,
        // Identical linkage: the newer side's value (including an
        // explicit clear) wins; otherwise follow the linkage side.
        linkedSeason = if (sameLinkage) newer.linkedSeason else linkageSide.linkedSeason,
        altTitles = unionStrings(local.altTitles, imported.altTitles),
        airing = airingSide.airing,
        airingStarted = airingSide.airingStarted,
        nextEpisode = airingSide.nextEpisode,
        nextEpisodeSeason = airingSide.nextEpisodeSeason,
        nextAirAt = airingSide.nextAirAt,
        lastAiredEpisode = airingSide.lastAiredEpisode,
        lastAiredEpisodeSeason = airingSide.lastAiredEpisodeSeason,
        lastAiredAt = airingSide.lastAiredAt,
        airingCheckedAt = maxOf(local.airingCheckedAt, imported.airingCheckedAt),
        episodeRatings = older.episodeRatings + newer.episodeRatings,
        episodeNotes = older.episodeNotes + newer.episodeNotes,
        rewatchCount = maxOf(local.rewatchCount, imported.rewatchCount),
        lists = unionStrings(local.lists, imported.lists),
        episodeDurationMin = maxOf(local.episodeDurationMin, imported.episodeDurationMin),
        shareComment = newer.shareComment.ifBlank { older.shareComment },
        seasonRatings = older.seasonRatings + newer.seasonRatings
    )

    // Status: never let a merge resurrect "not started" over real progress,
    // and keep Completed when the merged progress actually completes it.
    val status = when {
        merged.totalEpisodes > 0 && merged.watchedEpisodes >= merged.totalEpisodes &&
            (local.status == WatchStatus.Completed || imported.status == WatchStatus.Completed) ->
            WatchStatus.Completed
        newer.status == WatchStatus.PlanToWatch && merged.watchedEpisodes > 0 &&
            older.status == WatchStatus.Watching -> WatchStatus.Watching
        else -> newer.status
    }
    return merged.copy(status = status)
}

private fun MediaItem.effectiveSeasonsOrEmpty(): List<Season> =
    if (seasons.isNotEmpty()) seasons else emptyList()

private fun mergeSeasons(local: List<Season>, imported: List<Season>): List<Season> {
    if (local.isEmpty()) return imported
    if (imported.isEmpty()) return local
    val importedByNumber = imported.associateBy { it.number }
    val localNumbers = local.map { it.number }.toSet()
    val merged = local.map { season ->
        val other = importedByNumber[season.number] ?: return@map season
        Season(
            number = season.number,
            currentEp = maxOf(season.currentEp, other.currentEp),
            totalEp = maxOf(season.totalEp, other.totalEp),
            // Union episode files; on a number clash keep the local file
            // (its SAF grant is the one this device holds).
            episodes = (season.episodes + other.episodes)
                .distinctBy { it.number }
                .sortedBy { it.number }
        )
    }
    return (merged + imported.filterNot { it.number in localNumbers })
        .sortedBy { it.number }
}

private fun unionStrings(first: List<String>, second: List<String>): List<String> {
    val seen = first.map { it.lowercase() }.toMutableSet()
    return first + second.filter { seen.add(it.lowercase()) }
}
