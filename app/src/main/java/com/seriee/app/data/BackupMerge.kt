package com.seriee.app.data

/**
 * Field-wise merge for a merge-restore (issue #292), with deletion
 * tombstones (issue #387).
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
 * Deletions: the never-lose bias above resurrects values the user
 * deliberately cleared (rating reset to 0, a tag removed, a note
 * deleted) when an older backup still carries them. [MediaItem.deletedFields]
 * records a tombstone per cleared field/value, stamped at save time by
 * [stampDeletedFields]. In a merge, a tombstone newer than the other
 * copy's last edit wins — the deletion stays deleted. A value that was
 * re-added after the tombstone (the other copy was edited later) wins
 * and the tombstone is dropped. Backups written before tombstones
 * existed carry none, so their values are ambiguous: they are kept, as
 * before, and counted in [BackupMergeOutcome.ambiguousKept] so the
 * restore result can say so instead of silently resurrecting them.
 *
 * Order matches the old merge: imported order first, local-only titles
 * appended in local order.
 */

/** Tombstone keys for whole-field deletions. */
internal object DeletedField {
    const val RATING = "rating"
    const val DESCRIPTION = "description"
    const val POSTER = "poster"
    const val STREAM_URL = "streamUrl"
    const val SHARE_COMMENT = "shareComment"
    fun tag(value: String) = "tag:${value.lowercase()}"
    fun list(value: String) = "list:${value.lowercase()}"
    fun altTitle(value: String) = "altTitle:${value.lowercase()}"
    fun episodeRating(key: String) = "episodeRating:$key"
    fun episodeNote(key: String) = "episodeNote:$key"
    fun seasonRating(key: String) = "seasonRating:$key"
}

/** Outcome of a merge-restore, with conflict counts for the result summary. */
internal data class BackupMergeOutcome(
    val items: List<MediaItem>,
    /** Values a tombstone kept deleted instead of resurrecting. */
    val deletionsKept: Int,
    /** Values kept from a copy with no tombstone to prove a deletion. */
    val ambiguousKept: Int
)

internal fun mergeBackupItems(
    local: List<MediaItem>,
    imported: List<MediaItem>
): List<MediaItem> = mergeBackupItemsWithSummary(local, imported).items

internal fun mergeBackupItemsWithSummary(
    local: List<MediaItem>,
    imported: List<MediaItem>
): BackupMergeOutcome {
    val localById = local.associateBy { it.id }
    val importedIds = imported.map { it.id }.toSet()
    var deletionsKept = 0
    var ambiguousKept = 0
    val merged = imported.map { item ->
        val existing = localById[item.id]
        if (existing == null) {
            item
        } else {
            val outcome = mergeBackupItem(existing, item)
            deletionsKept += outcome.deletionsKept
            ambiguousKept += outcome.ambiguousKept
            outcome.items.single()
        }
    }
    return BackupMergeOutcome(
        items = merged + local.filterNot { it.id in importedIds },
        deletionsKept = deletionsKept,
        ambiguousKept = ambiguousKept
    )
}

/**
 * Stamps deletion tombstones by diffing [previous] against [current]:
 * a value present before and absent now was deliberately cleared.
 * Existing tombstones survive while their field stays absent and are
 * dropped when the value comes back. Pure, so the repository can run
 * it on every save and tests can pin the semantics.
 */
internal fun stampDeletedFields(
    previous: MediaItem,
    current: MediaItem,
    now: Long = System.currentTimeMillis()
): MediaItem {
    val present = presentDeletedFieldKeys(current)
    val tombstones = previous.deletedFields
        .filterKeys { it !in present }
        .toMutableMap()
    fun cleared(key: String, wasPresent: Boolean, isPresent: Boolean) {
        if (wasPresent && !isPresent) tombstones[key] = now
    }
    cleared(DeletedField.RATING, previous.rating != 0, current.rating != 0)
    cleared(DeletedField.DESCRIPTION, previous.description.isNotBlank(), current.description.isNotBlank())
    cleared(DeletedField.POSTER, previous.poster.isNotBlank(), current.poster.isNotBlank())
    cleared(DeletedField.STREAM_URL, previous.streamUrl.isNotBlank(), current.streamUrl.isNotBlank())
    cleared(DeletedField.SHARE_COMMENT, previous.shareComment.isNotBlank(), current.shareComment.isNotBlank())
    fun clearedValues(
        before: List<String>,
        after: List<String>,
        keyOf: (String) -> String
    ) {
        val afterKeys = after.map { it.lowercase() }.toSet()
        before.filter { it.lowercase() !in afterKeys }
            .forEach { tombstones[keyOf(it)] = now }
    }
    clearedValues(previous.tags, current.tags, DeletedField::tag)
    clearedValues(previous.lists, current.lists, DeletedField::list)
    clearedValues(previous.altTitles, current.altTitles, DeletedField::altTitle)
    fun clearedKeys(before: Map<String, *>, after: Map<String, *>, keyOf: (String) -> String) {
        (before.keys - after.keys).forEach { tombstones[keyOf(it)] = now }
    }
    clearedKeys(previous.episodeRatings, current.episodeRatings, DeletedField::episodeRating)
    clearedKeys(previous.episodeNotes, current.episodeNotes, DeletedField::episodeNote)
    clearedKeys(previous.seasonRatings, current.seasonRatings, DeletedField::seasonRating)
    // The incoming copy's own tombstones (e.g. a merge result being
    // saved) merge in, newest timestamp winning per key.
    current.deletedFields.forEach { (key, at) ->
        if (key !in present) tombstones[key] = maxOf(tombstones[key] ?: 0L, at)
    }
    if (tombstones == current.deletedFields) return current
    return current.copy(deletedFields = tombstones)
}

/** Tombstone keys whose value is currently present on [item]. */
private fun presentDeletedFieldKeys(item: MediaItem): Set<String> {
    val keys = mutableSetOf<String>()
    if (item.rating != 0) keys += DeletedField.RATING
    if (item.description.isNotBlank()) keys += DeletedField.DESCRIPTION
    if (item.poster.isNotBlank()) keys += DeletedField.POSTER
    if (item.streamUrl.isNotBlank()) keys += DeletedField.STREAM_URL
    if (item.shareComment.isNotBlank()) keys += DeletedField.SHARE_COMMENT
    item.tags.forEach { keys += DeletedField.tag(it) }
    item.lists.forEach { keys += DeletedField.list(it) }
    item.altTitles.forEach { keys += DeletedField.altTitle(it) }
    item.episodeRatings.keys.forEach { keys += DeletedField.episodeRating(it) }
    item.episodeNotes.keys.forEach { keys += DeletedField.episodeNote(it) }
    item.seasonRatings.keys.forEach { keys += DeletedField.seasonRating(it) }
    return keys
}

private class ConflictCounter {
    var deletionsKept = 0
    var ambiguousKept = 0
}

internal fun mergeBackupItem(local: MediaItem, imported: MediaItem): BackupMergeOutcome {
    val counter = ConflictCounter()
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

    /**
     * A blank scalar on the newer side falls back to the older value —
     * unless the newer side carries a tombstone for it that postdates
     * the older copy's last edit, which proves the blank is a deliberate
     * deletion. Without a tombstone the fallback is ambiguous (the value
     * may have been cleared before tombstones existed) and is counted.
     */
    fun scalar(key: String, newerValue: String, olderValue: String): String {
        if (newerValue.isNotBlank()) return newerValue
        if (olderValue.isBlank()) return newerValue
        val deletedAt = newer.deletedFields[key]
        return if (deletedAt != null && deletedAt > older.updatedAt) {
            counter.deletionsKept++
            newerValue
        } else {
            counter.ambiguousKept++
            olderValue
        }
    }

    val rating = when {
        newer.rating != 0 -> newer.rating
        older.rating == 0 -> 0
        else -> {
            val deletedAt = newer.deletedFields[DeletedField.RATING]
            if (deletedAt != null && deletedAt > older.updatedAt) {
                counter.deletionsKept++
                0
            } else {
                counter.ambiguousKept++
                older.rating
            }
        }
    }

    val merged = newer.copy(
        poster = scalar(DeletedField.POSTER, newer.poster, older.poster),
        currentEp = currentEp,
        totalEp = totalEp,
        pinned = local.pinned || imported.pinned,
        streamUrl = scalar(DeletedField.STREAM_URL, newer.streamUrl, older.streamUrl),
        videoPath = newer.videoPath.ifBlank { older.videoPath },
        videoUri = newer.videoUri.ifBlank { older.videoUri },
        releaseDate = newer.releaseDate ?: older.releaseDate,
        tags = mergeValues(local, imported, { it.tags }, DeletedField::tag, counter),
        rating = rating,
        updatedAt = maxOf(local.updatedAt, imported.updatedAt),
        seasons = seasons,
        description = scalar(DeletedField.DESCRIPTION, newer.description, older.description),
        source = linkageSide.source,
        sourceId = linkageSide.sourceId,
        // Identical linkage confirmed in-app keeps its trust; anything
        // arriving only from the backup stays untrusted (#173).
        sourceTrusted = if (sameLinkage) local.sourceTrusted else linkageSide.sourceTrusted,
        // Identical linkage: the newer side's value (including an
        // explicit clear) wins; otherwise follow the linkage side.
        linkedSeason = if (sameLinkage) newer.linkedSeason else linkageSide.linkedSeason,
        altTitles = mergeValues(local, imported, { it.altTitles }, DeletedField::altTitle, counter),
        airing = airingSide.airing,
        airingStarted = airingSide.airingStarted,
        nextEpisode = airingSide.nextEpisode,
        nextEpisodeSeason = airingSide.nextEpisodeSeason,
        nextAirAt = airingSide.nextAirAt,
        lastAiredEpisode = airingSide.lastAiredEpisode,
        lastAiredEpisodeSeason = airingSide.lastAiredEpisodeSeason,
        lastAiredAt = airingSide.lastAiredAt,
        airingCheckedAt = maxOf(local.airingCheckedAt, imported.airingCheckedAt),
        episodeRatings = mergeMap(local, imported, { it.episodeRatings }, DeletedField::episodeRating, counter),
        episodeNotes = mergeMap(local, imported, { it.episodeNotes }, DeletedField::episodeNote, counter),
        rewatchCount = maxOf(local.rewatchCount, imported.rewatchCount),
        lists = mergeValues(local, imported, { it.lists }, DeletedField::list, counter),
        episodeDurationMin = maxOf(local.episodeDurationMin, imported.episodeDurationMin),
        shareComment = scalar(DeletedField.SHARE_COMMENT, newer.shareComment, older.shareComment),
        seasonRatings = mergeMap(local, imported, { it.seasonRatings }, DeletedField::seasonRating, counter)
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

    // Tombstones from both sides survive for fields still absent after
    // the merge (newest wins), so a third, older backup cannot resurrect
    // them either. A tombstone whose value is back is dropped.
    val present = presentDeletedFieldKeys(merged)
    val tombstones = (local.deletedFields.keys + imported.deletedFields.keys)
        .filter { it !in present }
        .associateWith {
            maxOf(local.deletedFields[it] ?: 0L, imported.deletedFields[it] ?: 0L)
        }

    return BackupMergeOutcome(
        items = listOf(merged.copy(status = status, deletedFields = tombstones)),
        deletionsKept = counter.deletionsKept,
        ambiguousKept = counter.ambiguousKept
    )
}

/**
 * Unions a string list, dropping values the other side tombstoned after
 * this side's last edit. A value present on only one side with no
 * tombstone anywhere is ambiguous only when the side missing it was
 * edited later (it may have been removed before tombstones existed);
 * that case is kept and counted.
 */
private fun mergeValues(
    local: MediaItem,
    imported: MediaItem,
    valuesOf: (MediaItem) -> List<String>,
    keyOf: (String) -> String,
    counter: ConflictCounter
): List<String> {
    fun survives(value: String, holder: MediaItem, other: MediaItem): Boolean {
        if (valuesOf(other).any { it.equals(value, ignoreCase = true) }) return true
        val deletedAt = other.deletedFields[keyOf(value)]
        return when {
            deletedAt != null && deletedAt > holder.updatedAt -> {
                counter.deletionsKept++
                false
            }
            deletedAt == null && other.updatedAt > holder.updatedAt -> {
                counter.ambiguousKept++
                true
            }
            else -> true
        }
    }
    val keptLocal = valuesOf(local).filter { survives(it, local, imported) }
    val keptImported = valuesOf(imported).filter { survives(it, imported, local) }
    return unionStrings(keptLocal, keptImported)
}

/** Map twin of [mergeValues]; on a shared key the newer side wins. */
private fun <V> mergeMap(
    local: MediaItem,
    imported: MediaItem,
    mapOf: (MediaItem) -> Map<String, V>,
    keyOf: (String) -> String,
    counter: ConflictCounter
): Map<String, V> {
    val newer = if (imported.updatedAt > local.updatedAt) imported else local
    val older = if (newer === local) imported else local
    val result = LinkedHashMap<String, V>()
    for ((key, value) in mapOf(older)) {
        if (key in mapOf(newer)) continue
        val deletedAt = newer.deletedFields[keyOf(key)]
        when {
            deletedAt != null && deletedAt > older.updatedAt -> counter.deletionsKept++
            deletedAt == null && newer.updatedAt > older.updatedAt -> {
                counter.ambiguousKept++
                result[key] = value
            }
            else -> result[key] = value
        }
    }
    result.putAll(mapOf(newer))
    return result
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
