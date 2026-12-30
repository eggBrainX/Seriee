package com.seriee.app.data

import java.security.MessageDigest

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
 *   (ties keep the local copy), with blank/zero/default values falling
 *   back to the other side so a merge never erases data,
 * - tags, lists, alt titles, episode files and per-episode/season
 *   ratings and notes are unioned (newer side wins per key),
 * - airing fields come from the side checked most recently,
 * - source linkage trust follows the side that provided the linkage, so
 *   an untrusted backup linkage stays untrusted (#173) while a locally
 *   confirmed identical linkage keeps its trust.
 *
 * Empty/default values on the newer copy are not trusted as deliberate
 * edits by themselves: a sparse or older-format backup parses with
 * defaults (blank title/collection, [MediaType.Series], season 1,
 * [WatchStatus.Watching], reminder/mute/pin off, no poster-language
 * override), and taking those at face value wiped the local values even
 * when the backup copy was nominally newer. They fall back to the older
 * copy unless a tombstone proves the newer side deliberately cleared /
 * switched the field (see below). A fallback from a strictly newer
 * default with no tombstone is ambiguous — the field may have been
 * cleared before tombstones covered it — and is counted in
 * [BackupMergeOutcome.ambiguousKept].
 *
 * Timestamps are compared through an effective value: a missing
 * [MediaItem.updatedAt] (<= 0) is the oldest possible edit, and a
 * future timestamp (a backup from a device whose clock runs ahead; the
 * parser tolerates up to +7 days of skew) is clamped to now. Without
 * the clamp a future-dated copy won every conflict and the merged
 * [MediaItem.updatedAt] stayed in the future, so real local edits kept
 * losing merges until the clock caught up. Tombstone and
 * airing-checked timestamps are clamped the same way.
 *
 * Deletions: the never-lose bias above resurrects values the user
 * deliberately cleared (rating reset to 0, a tag removed, a note
 * deleted, a title unpinned/unlinked, a season or episode file removed)
 * when an older backup still carries them. [MediaItem.deletedFields]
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
    const val VIDEO_PATH = "videoPath"
    const val VIDEO_URI = "videoUri"
    const val RELEASE_DATE = "releaseDate"
    const val PINNED = "pinned"
    const val REMINDER = "reminderEnabled"
    const val NOTIFICATIONS_MUTED = "notificationsMuted"
    const val COLLECTION = "collection"
    const val POSTER_LANGUAGE = "posterLanguage"
    /** Source linkage removed (unlink); value is the blank sourceId. */
    const val LINKAGE = "linkage"
    /** Deliberate Movie -> Series switch (Series is the parse default). */
    const val TYPE_MOVIE = "type:movie"
    /** Deliberate reset of the flat season counter back to 1. */
    const val SEASON = "season"
    // Sparse-default fields (hunt9 M10): defaults a sparse backup
    // parses to must not reset these without a deliberate-switch stamp.
    const val REMINDER_TIMING = "reminderTiming"
    const val REMINDER_SEASON = "reminderSeason"
    const val FOLLOW_NEXT_SEASON = "followNextSeason"
    const val SCHEDULE_OVERRIDE = "scheduleOverride"
    const val SPOILER_GUARD_OFF = "spoilerGuardOff"
    // Deliberate downward corrections (hunt9 M10): max-wins progress
    // resurrects a corrected-down value unless the correction is
    // tombstoned like a deletion.
    const val PROGRESS = "progress"
    const val TOTAL_EP = "totalEp"
    const val REWATCH = "rewatchCount"
    const val EPISODE_DURATION = "episodeDurationMin"
    fun seasonProgress(number: Int) = "seasonProgress:S$number"

    fun tag(value: String) = valueKey("tag", value)
    fun list(value: String) = valueKey("list", value)
    fun altTitle(value: String) = valueKey("altTitle", value)
    fun episodeRating(key: String) = "episodeRating:$key"
    fun episodeNote(key: String) = "episodeNote:$key"
    fun seasonRating(key: String) = "seasonRating:$key"
    /** Previous watch status, stamped when the status changes away. */
    fun status(status: WatchStatus) = "status:${status.name.lowercase()}"
    /** A whole season removed from the season list. */
    fun seasonRemoved(number: Int) = "seasonRemoved:S$number"
    /** One episode file removed from a season. */
    fun episodeFile(season: Int, episode: Int) = "episodeFile:S${season}E$episode"

    /**
     * Longest tombstone key the backup parser keeps
     * (`SerieeRepository.parseDeletedFields` drops keys over 200 chars).
     * A tag/list/alt-title longer than that used to produce a tombstone
     * that silently vanished on the next save/load round-trip, so the
     * deleted value resurrected on the following merge-restore. Keys
     * that would exceed the cap are hashed instead (see [valueKey]), so
     * every key this object produces survives the round-trip.
     */
    const val MAX_KEY_CHARS = 200

    /**
     * Key for a value-carrying tombstone. Short values keep the plain
     * `prefix:value` form existing backups already carry; a value that
     * would push the key past [MAX_KEY_CHARS] becomes
     * `prefix#<sha-256 hex of the lowercased value>`. Stamping,
     * presence checks and merge lookups all go through here, so the
     * hashed form matches consistently on both sides of a merge.
     */
    private fun valueKey(prefix: String, value: String): String {
        val plain = "$prefix:${value.lowercase()}"
        if (plain.length <= MAX_KEY_CHARS) return plain
        return "$prefix#${sha256Hex("$prefix\n${value.lowercase()}")}"
    }

    /**
     * Rewrites a legacy over-long plain key (`tag:<300 chars>`, written
     * before hashing existed) to its hashed form; every other key is
     * returned unchanged. Applied to tombstone maps entering a merge or
     * a stamp so a legacy key that survived in memory still matches the
     * hashed lookup. (A legacy key inside a backup *file* is still
     * dropped by the parser's 200-char cap before it reaches here;
     * raising that cap or normalising during parse is a
     * SerieeRepository change.)
     */
    fun normalizeKey(key: String): String {
        if (key.length <= MAX_KEY_CHARS) return key
        for (prefix in listOf("tag", "list", "altTitle")) {
            if (key.startsWith("$prefix:")) {
                return valueKey(prefix, key.removePrefix("$prefix:"))
            }
        }
        return key
    }

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

/** [DeletedField.normalizeKey] over a whole tombstone map, newest wins. */
private fun normalizeDeletedFields(fields: Map<String, Long>): Map<String, Long> {
    if (fields.keys.none { DeletedField.normalizeKey(it) != it }) return fields
    val result = LinkedHashMap<String, Long>()
    for ((key, at) in fields) {
        val normalized = DeletedField.normalizeKey(key)
        result[normalized] = maxOf(result[normalized] ?: 0L, at)
    }
    return result
}

private fun MediaItem.withNormalizedTombstones(): MediaItem {
    val normalized = normalizeDeletedFields(deletedFields)
    return if (normalized == deletedFields) this else copy(deletedFields = normalized)
}

/**
 * Effective edit time for merge comparisons: missing (<= 0) is oldest,
 * future is clamped to [now] so a skewed-clock backup cannot keep
 * winning conflicts — or keep the merged item future-dated — for days.
 */
private fun effectiveUpdatedAt(item: MediaItem, now: Long): Long =
    item.updatedAt.coerceIn(0L, now)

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
    imported: List<MediaItem>,
    now: Long = System.currentTimeMillis()
): List<MediaItem> = mergeBackupItemsWithSummary(local, imported, now).items

internal fun mergeBackupItemsWithSummary(
    local: List<MediaItem>,
    imported: List<MediaItem>,
    now: Long = System.currentTimeMillis(),
    // Cancellation/progress checkpoint (hunt10 M3): invoked
    // periodically so a huge merge stays cancellable.
    checkpoint: (() -> Unit)? = null
): BackupMergeOutcome {
    // Duplicate ids: newest copy wins deterministically on both sides
    // instead of associateBy last-wins / duplicated merge results.
    fun dedupe(items: List<MediaItem>): List<MediaItem> {
        val byId = LinkedHashMap<String, MediaItem>()
        for (item in items) {
            val prev = byId[item.id]
            if (prev == null || item.updatedAt >= prev.updatedAt) byId[item.id] = item
        }
        return byId.values.toList()
    }
    val localDeduped = dedupe(local)
    val importedDeduped = dedupe(imported)
    val localById = localDeduped.associateBy { it.id }
    val importedIds = importedDeduped.map { it.id }.toSet()
    var deletionsKept = 0
    var ambiguousKept = 0
    var mergedCount = 0
    val merged = importedDeduped.map { item ->
        if (++mergedCount % 256 == 0) checkpoint?.invoke()
        val existing = localById[item.id]
        if (existing == null) {
            // Imported-only titles still get their timestamps clamped:
            // a future updatedAt/tombstone must not be stored as-is and
            // then win every later merge.
            item.withNormalizedTombstones().copy(
                updatedAt = effectiveUpdatedAt(item, now),
                deletedFields = normalizeDeletedFields(item.deletedFields)
                    .mapValues { (_, at) -> at.coerceAtMost(now) }
            )
        } else {
            val outcome = mergeBackupItem(existing, item, now)
            deletionsKept += outcome.deletionsKept
            ambiguousKept += outcome.ambiguousKept
            outcome.items.single()
        }
    }
    return BackupMergeOutcome(
        items = merged + localDeduped.filterNot { it.id in importedIds }
            .map { it.withNormalizedTombstones() },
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
    val previous = previous.withNormalizedTombstones()
    val current = current.withNormalizedTombstones()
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
    cleared(DeletedField.VIDEO_PATH, previous.videoPath.isNotBlank(), current.videoPath.isNotBlank())
    cleared(DeletedField.VIDEO_URI, previous.videoUri.isNotBlank(), current.videoUri.isNotBlank())
    // The whole schedule (precision + date/month) is one field: clearing
    // an exact date to TBA, or a month to nothing, is the deletion.
    cleared(
        DeletedField.RELEASE_DATE,
        ReleaseSchedules.of(previous).rank > 0,
        ReleaseSchedules.of(current).rank > 0
    )
    // Boolean opt-ins: switching one off is a deletion of the "on"
    // state, so an older backup cannot switch it back on.
    cleared(DeletedField.PINNED, previous.pinned, current.pinned)
    cleared(DeletedField.REMINDER, previous.reminderEnabled, current.reminderEnabled)
    cleared(DeletedField.NOTIFICATIONS_MUTED, previous.notificationsMuted, current.notificationsMuted)
    cleared(DeletedField.COLLECTION, previous.collection.isNotBlank(), current.collection.isNotBlank())
    cleared(DeletedField.POSTER_LANGUAGE, previous.posterLanguage != null, current.posterLanguage != null)
    // Unlinking: the linkage is gone, an older backup must not restore it.
    cleared(DeletedField.LINKAGE, previous.sourceId.isNotBlank(), current.sourceId.isNotBlank())
    // Defaults that a sparse backup also produces: only a stamped
    // switch proves the default on this copy was deliberate.
    cleared(
        DeletedField.TYPE_MOVIE,
        previous.type == MediaType.Movie,
        current.type == MediaType.Movie
    )
    cleared(DeletedField.SEASON, previous.season > 1, current.season > 1)
    cleared(
        DeletedField.REMINDER_TIMING,
        previous.reminderTiming != ReminderTiming.AtRelease,
        current.reminderTiming != ReminderTiming.AtRelease
    )
    cleared(
        DeletedField.REMINDER_SEASON,
        previous.reminderSeason != null, current.reminderSeason != null
    )
    cleared(DeletedField.FOLLOW_NEXT_SEASON, previous.followNextSeason, current.followNextSeason)
    cleared(
        DeletedField.SCHEDULE_OVERRIDE,
        previous.scheduleOverrideDay != null || previous.scheduleOverrideMinute != null,
        current.scheduleOverrideDay != null || current.scheduleOverrideMinute != null
    )
    cleared(
        DeletedField.SPOILER_GUARD_OFF,
        !previous.spoilerGuardUnaired, !current.spoilerGuardUnaired
    )
    // Downward corrections are deletions of the higher value.
    val correctionCleared = mutableSetOf<String>()
    fun corrected(key: String, before: Int, after: Int) {
        if (after < before) tombstones[key] = now
        else if (after > before) correctionCleared += key
    }
    corrected(DeletedField.PROGRESS, previous.currentEp, current.currentEp)
    corrected(DeletedField.TOTAL_EP, previous.totalEp, current.totalEp)
    corrected(DeletedField.REWATCH, previous.rewatchCount, current.rewatchCount)
    corrected(
        DeletedField.EPISODE_DURATION,
        previous.episodeDurationMin, current.episodeDurationMin
    )
    for (season in previous.seasons) {
        val kept = current.seasons.firstOrNull { it.number == season.number }
        if (kept != null) {
            corrected(
                DeletedField.seasonProgress(season.number),
                season.currentEp, kept.currentEp
            )
            corrected(
                DeletedField.seasonProgress(season.number) + ":total",
                season.totalEp, kept.totalEp
            )
        }
    }
    correctionCleared.forEach { tombstones.remove(it) }
    if (previous.status != current.status) {
        tombstones[DeletedField.status(previous.status)] = now
    }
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
    // Seasons and their episode files: the merge unions both, so a
    // removed season/file needs a tombstone or an older backup's union
    // brings it back. A removed season stamps its files too, so
    // re-adding the season empty does not resurrect the old files.
    val currentSeasons = current.seasons.associateBy { it.number }
    for (season in previous.seasons) {
        val kept = currentSeasons[season.number]
        if (kept == null) {
            tombstones[DeletedField.seasonRemoved(season.number)] = now
        }
        val keptEpisodes = kept?.episodes?.map { it.number }?.toSet().orEmpty()
        season.episodes
            .filter { it.number !in keptEpisodes }
            .forEach {
                tombstones[DeletedField.episodeFile(season.number, it.number)] = now
            }
    }
    // The incoming copy's own tombstones (e.g. a merge result being
    // saved) merge in, newest timestamp winning per key.
    current.deletedFields.forEach { (key, at) ->
        if (key !in present && key !in correctionCleared) {
            tombstones[key] = maxOf(tombstones[key] ?: 0L, at)
        }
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
    if (item.videoPath.isNotBlank()) keys += DeletedField.VIDEO_PATH
    if (item.videoUri.isNotBlank()) keys += DeletedField.VIDEO_URI
    if (ReleaseSchedules.of(item).rank > 0) keys += DeletedField.RELEASE_DATE
    if (item.pinned) keys += DeletedField.PINNED
    if (item.reminderEnabled) keys += DeletedField.REMINDER
    if (item.notificationsMuted) keys += DeletedField.NOTIFICATIONS_MUTED
    if (item.collection.isNotBlank()) keys += DeletedField.COLLECTION
    if (item.posterLanguage != null) keys += DeletedField.POSTER_LANGUAGE
    if (item.sourceId.isNotBlank()) keys += DeletedField.LINKAGE
    if (item.type == MediaType.Movie) keys += DeletedField.TYPE_MOVIE
    if (item.season > 1) keys += DeletedField.SEASON
    if (item.reminderTiming != ReminderTiming.AtRelease) keys += DeletedField.REMINDER_TIMING
    if (item.reminderSeason != null) keys += DeletedField.REMINDER_SEASON
    if (item.followNextSeason) keys += DeletedField.FOLLOW_NEXT_SEASON
    if (item.scheduleOverrideDay != null || item.scheduleOverrideMinute != null) {
        keys += DeletedField.SCHEDULE_OVERRIDE
    }
    if (!item.spoilerGuardUnaired) keys += DeletedField.SPOILER_GUARD_OFF
    keys += DeletedField.status(item.status)
    item.tags.forEach { keys += DeletedField.tag(it) }
    item.lists.forEach { keys += DeletedField.list(it) }
    item.altTitles.forEach { keys += DeletedField.altTitle(it) }
    item.episodeRatings.keys.forEach { keys += DeletedField.episodeRating(it) }
    item.episodeNotes.keys.forEach { keys += DeletedField.episodeNote(it) }
    item.seasonRatings.keys.forEach { keys += DeletedField.seasonRating(it) }
    for (season in item.seasons) {
        keys += DeletedField.seasonRemoved(season.number)
        season.episodes.forEach {
            keys += DeletedField.episodeFile(season.number, it.number)
        }
    }
    return keys
}

private class ConflictCounter {
    var deletionsKept = 0
    var ambiguousKept = 0
}

internal fun mergeBackupItem(
    local: MediaItem,
    imported: MediaItem,
    now: Long = System.currentTimeMillis()
): BackupMergeOutcome {
    val counter = ConflictCounter()
    val local = local.withNormalizedTombstones()
    val imported = imported.withNormalizedTombstones()
    val localAt = effectiveUpdatedAt(local, now)
    val importedAt = effectiveUpdatedAt(imported, now)
    // Newer copy provides scalar fields; ties keep local so restoring the
    // same backup twice is a no-op instead of a flip-flop. Comparison
    // uses effective timestamps: missing is oldest, future is clamped.
    val newer = if (importedAt > localAt) imported else local
    val older = if (newer === local) imported else local
    val newerAt = maxOf(localAt, importedAt)
    val olderAt = minOf(localAt, importedAt)

    val seasons = mergeSeasons(local, imported, localAt, importedAt, now, counter)
    // Downward correction tombstone on the newer side beats max-wins.
    fun correctedValue(key: String, newerValue: Int, olderValue: Int): Int {
        val deletedAt = newer.deletedFields[key]?.coerceAtMost(now)
        return if (deletedAt != null && deletedAt >= olderAt && newerValue < olderValue) {
            counter.deletionsKept++
            newerValue
        } else {
            maxOf(newerValue, olderValue)
        }
    }
    val currentEp = correctedValue(DeletedField.PROGRESS, newer.currentEp, older.currentEp)
    val totalEp = correctedValue(DeletedField.TOTAL_EP, newer.totalEp, older.totalEp)

    // Airing fields come from the side checked most recently, with the
    // same future clamp: a skewed checked-at must not win forever.
    val localCheckedAt = local.airingCheckedAt.coerceIn(0L, now)
    val importedCheckedAt = imported.airingCheckedAt.coerceIn(0L, now)
    val airingSide = if (importedCheckedAt > localCheckedAt) imported else local

    /**
     * True when [holder] carries a tombstone for [key] that postdates
     * the other copy's last edit — proof the absence is deliberate.
     * Future tombstone timestamps are clamped to [now] first.
     */
    fun tombstoned(holder: MediaItem, key: String): Boolean {
        val deletedAt = holder.deletedFields[key] ?: return false
        // Tie goes to the deletion (hunt9 M10): delete+edit in the
        // same millisecond must not resurrect the deleted value.
        return deletedAt.coerceAtMost(now) >= olderAt
    }

    /**
     * A blank scalar on the newer side falls back to the older value —
     * unless the newer side carries a tombstone for it that postdates
     * the older copy's last edit, which proves the blank is a deliberate
     * deletion. Without a tombstone the fallback is ambiguous (the value
     * may have been cleared before tombstones existed) and is counted
     * when the blank side is strictly newer.
     */
    fun scalar(key: String, newerValue: String, olderValue: String): String {
        if (newerValue.isNotBlank()) return newerValue
        if (olderValue.isBlank()) return newerValue
        return if (tombstoned(newer, key)) {
            counter.deletionsKept++
            newerValue
        } else {
            if (newerAt > olderAt) counter.ambiguousKept++
            olderValue
        }
    }

    /** Nullable twin of [scalar] (release date, poster language). */
    fun <T> nullableScalar(key: String, newerValue: T?, olderValue: T?): T? {
        if (newerValue != null) return newerValue
        if (olderValue == null) return null
        return if (tombstoned(newer, key)) {
            counter.deletionsKept++
            null
        } else {
            if (newerAt > olderAt) counter.ambiguousKept++
            olderValue
        }
    }

    /**
     * Boolean opt-in (pin / reminder / mute): "on" on either side is
     * kept unless the off side is newer and tombstoned — an unpin /
     * reminder-off / unmute must stick, but a sparse backup's default
     * `false` must not switch a local opt-in off. This replaces the old
     * pinned OR-merge, under which unpinning never survived a restore.
     */
    fun optIn(key: String, newerValue: Boolean, olderValue: Boolean): Boolean {
        if (newerValue || !olderValue) return newerValue
        return if (tombstoned(newer, key)) {
            counter.deletionsKept++
            false
        } else {
            if (newerAt > olderAt) counter.ambiguousKept++
            true
        }
    }

    val rating = when {
        newer.rating != 0 -> newer.rating
        older.rating == 0 -> 0
        else -> {
            if (tombstoned(newer, DeletedField.RATING)) {
                counter.deletionsKept++
                0
            } else {
                if (newerAt > olderAt) counter.ambiguousKept++
                older.rating
            }
        }
    }

    // Linkage trust follows whoever provided the source/id pair. A
    // blank linkage on the newer side falls back to the older linkage
    // only without an unlink tombstone; with one, the title stays
    // unlinked instead of the fallback resurrecting the linkage.
    val sameLinkage = local.source.equals(imported.source, ignoreCase = true) &&
        local.sourceId == imported.sourceId && local.sourceId.isNotBlank()
    val linkageSide: MediaItem? = when {
        newer.sourceId.isNotBlank() -> newer
        older.sourceId.isBlank() -> null
        tombstoned(newer, DeletedField.LINKAGE) -> {
            counter.deletionsKept++
            null
        }
        else -> {
            if (newerAt > olderAt) counter.ambiguousKept++
            older
        }
    }

    // Default-valued fields on the newer copy (what a sparse or
    // older-format backup parses to) fall back to the older copy unless
    // a tombstone proves a deliberate switch to the default.
    val type = if (newer.type == MediaType.Series && older.type == MediaType.Movie) {
        if (tombstoned(newer, DeletedField.TYPE_MOVIE)) {
            counter.deletionsKept++
            MediaType.Series
        } else {
            if (newerAt > olderAt) counter.ambiguousKept++
            MediaType.Movie
        }
    } else {
        newer.type
    }
    val season = if (newer.season <= 1 && older.season > 1) {
        if (tombstoned(newer, DeletedField.SEASON)) {
            counter.deletionsKept++
            1
        } else {
            if (newerAt > olderAt) counter.ambiguousKept++
            older.season
        }
    } else {
        newer.season.coerceAtLeast(1)
    }
    // Watching is the parse default for a missing/unknown status; a
    // deliberate move back to Watching stamps the previous status.
    val baseStatus = if (
        newer.status == WatchStatus.Watching && older.status != WatchStatus.Watching
    ) {
        if (tombstoned(newer, DeletedField.status(older.status))) {
            counter.deletionsKept++
            WatchStatus.Watching
        } else {
            if (newerAt > olderAt) counter.ambiguousKept++
            older.status
        }
    } else {
        newer.status
    }

    // Release schedule merges as one unit (precision + date/month +
    // manual flag): mixing a newer TBA precision with an older exact
    // date would resurrect a date the newer side deliberately
    // dropped, and mixing the manual flag across sides could strip
    // its overwrite protection. An empty newer schedule (what an old
    // or sparse backup parses to) falls back to the older one unless
    // tombstoned, mirroring nullableScalar.
    val newerSchedule = ReleaseSchedules.of(newer)
    val olderSchedule = ReleaseSchedules.of(older)
    val scheduleSide: MediaItem = when {
        newerSchedule.rank > 0 -> newer
        olderSchedule.rank == 0 -> newer
        tombstoned(newer, DeletedField.RELEASE_DATE) -> {
            counter.deletionsKept++
            newer
        }
        else -> {
            if (newerAt > olderAt) counter.ambiguousKept++
            older
        }
    }
    val mergedSchedule = ReleaseSchedules.of(scheduleSide)

    val mergedLists = mergeValues(
        local, imported, localAt, importedAt, now, { it.lists }, DeletedField::list, counter
    )
    val merged = newer.copy(
        // A blank title is never a deliberate edit; keep the real one.
        title = newer.title.ifBlank { older.title },
        type = type,
        poster = scalar(DeletedField.POSTER, newer.poster, older.poster),
        season = season,
        currentEp = currentEp,
        totalEp = totalEp,
        pinned = optIn(DeletedField.PINNED, newer.pinned, older.pinned),
        streamUrl = scalar(DeletedField.STREAM_URL, newer.streamUrl, older.streamUrl),
        videoPath = scalar(DeletedField.VIDEO_PATH, newer.videoPath, older.videoPath),
        videoUri = scalar(DeletedField.VIDEO_URI, newer.videoUri, older.videoUri),
        releaseDate = mergedSchedule.releaseDate,
        schedulePrecision = mergedSchedule.precision,
        releaseYear = mergedSchedule.year,
        releaseMonth = mergedSchedule.month,
        // Manual protection follows the side that provided the
        // schedule; identical schedules keep it if either side had it.
        scheduleManual = if (newerSchedule == olderSchedule) {
            local.scheduleManual || imported.scheduleManual
        } else {
            scheduleSide.scheduleManual
        },
        scheduleCheckedAt = maxOf(
            local.scheduleCheckedAt.coerceIn(0L, now),
            imported.scheduleCheckedAt.coerceIn(0L, now)
        ),
        reminderEnabled = optIn(
            DeletedField.REMINDER, newer.reminderEnabled, older.reminderEnabled
        ),
        reminderOptOut = newer.reminderOptOut && !optIn(
            DeletedField.REMINDER, newer.reminderEnabled, older.reminderEnabled
        ),
        tags = mergeValues(local, imported, localAt, importedAt, now, { it.tags }, DeletedField::tag, counter),
        rating = rating,
        updatedAt = newerAt,
        seasons = seasons,
        description = scalar(DeletedField.DESCRIPTION, newer.description, older.description),
        source = linkageSide?.source ?: "",
        sourceId = linkageSide?.sourceId ?: "",
        // Identical linkage confirmed in-app keeps its trust; anything
        // arriving only from the backup stays untrusted (#173). With no
        // linkage at all the newer copy's flag is kept, as before.
        sourceTrusted = when {
            sameLinkage -> local.sourceTrusted
            linkageSide != null -> linkageSide.sourceTrusted
            else -> newer.sourceTrusted
        },
        // Identical linkage: the newer side's value (including an
        // explicit clear) wins; otherwise follow the linkage side, and
        // an unlinked title has no linked season.
        // Same linkage: linkedSeason is part of the linkage identity
        // and stays the LOCAL value (hunt10 M5) — an untrusted backup
        // must not redirect trusted AniList pushes to another season.
        linkedSeason = if (sameLinkage) local.linkedSeason else linkageSide?.linkedSeason,
        altTitles = mergeValues(local, imported, localAt, importedAt, now, { it.altTitles }, DeletedField::altTitle, counter),
        airing = airingSide.airing,
        airingStarted = airingSide.airingStarted,
        nextEpisode = airingSide.nextEpisode,
        nextEpisodeSeason = airingSide.nextEpisodeSeason,
        nextAirAt = airingSide.nextAirAt,
        lastAiredEpisode = airingSide.lastAiredEpisode,
        lastAiredEpisodeSeason = airingSide.lastAiredEpisodeSeason,
        lastAiredAt = airingSide.lastAiredAt,
        airingCheckedAt = maxOf(localCheckedAt, importedCheckedAt),
        episodeRatings = mergeMap(local, imported, localAt, importedAt, now, { it.episodeRatings }, DeletedField::episodeRating, counter),
        episodeNotes = mergeMap(local, imported, localAt, importedAt, now, { it.episodeNotes }, DeletedField::episodeNote, counter),
        rewatchCount = correctedValue(
            DeletedField.REWATCH, newer.rewatchCount, older.rewatchCount
        ),
        lists = mergedLists,
        // Drag order follows the newer side per list; positions for
        // lists the merge dropped are pruned below with the result.
        // Positions for lists the merge dropped are pruned here.
        listPositions = (older.listPositions + newer.listPositions)
            .filterKeys { key ->
                mergedLists.any { it.equals(key, ignoreCase = true) }
            },
        episodeDurationMin = correctedValue(
            DeletedField.EPISODE_DURATION,
            newer.episodeDurationMin, older.episodeDurationMin
        ),
        shareComment = scalar(DeletedField.SHARE_COMMENT, newer.shareComment, older.shareComment),
        notificationsMuted = optIn(
            DeletedField.NOTIFICATIONS_MUTED,
            newer.notificationsMuted,
            older.notificationsMuted
        ),
        seasonRatings = mergeMap(local, imported, localAt, importedAt, now, { it.seasonRatings }, DeletedField::seasonRating, counter),
        posterLanguage = nullableScalar(
            DeletedField.POSTER_LANGUAGE, newer.posterLanguage, older.posterLanguage
        ),
        collection = scalar(DeletedField.COLLECTION, newer.collection, older.collection),
        // Sparse-default fields fall back like every other scalar
        // (hunt9 M10) instead of resetting to the parse default.
        reminderTiming = when {
            newer.reminderTiming != ReminderTiming.AtRelease -> newer.reminderTiming
            older.reminderTiming == ReminderTiming.AtRelease -> newer.reminderTiming
            tombstoned(newer, DeletedField.REMINDER_TIMING) -> {
                counter.deletionsKept++; newer.reminderTiming
            }
            else -> {
                if (newerAt > olderAt) counter.ambiguousKept++
                older.reminderTiming
            }
        },
        reminderSeason = nullableScalar(
            DeletedField.REMINDER_SEASON, newer.reminderSeason, older.reminderSeason
        ),
        followNextSeason = optIn(
            DeletedField.FOLLOW_NEXT_SEASON,
            newer.followNextSeason, older.followNextSeason
        ),
        scheduleOverrideDay = if (
            newer.scheduleOverrideDay != null || newer.scheduleOverrideMinute != null ||
            (older.scheduleOverrideDay == null && older.scheduleOverrideMinute == null)
        ) {
            newer.scheduleOverrideDay
        } else if (tombstoned(newer, DeletedField.SCHEDULE_OVERRIDE)) {
            counter.deletionsKept++; null
        } else {
            if (newerAt > olderAt) counter.ambiguousKept++
            older.scheduleOverrideDay
        },
        scheduleOverrideMinute = if (
            newer.scheduleOverrideDay != null || newer.scheduleOverrideMinute != null ||
            (older.scheduleOverrideDay == null && older.scheduleOverrideMinute == null)
        ) {
            newer.scheduleOverrideMinute
        } else if (tombstoned(newer, DeletedField.SCHEDULE_OVERRIDE)) {
            null
        } else {
            older.scheduleOverrideMinute
        },
        spoilerGuardUnaired = when {
            !newer.spoilerGuardUnaired -> false
            older.spoilerGuardUnaired -> true
            tombstoned(newer, DeletedField.SPOILER_GUARD_OFF) -> {
                counter.deletionsKept++; true
            }
            else -> {
                if (newerAt > olderAt) counter.ambiguousKept++
                false
            }
        }
    )

    // Status: never let a merge resurrect "not started" over real progress,
    // and keep Completed when the merged progress actually completes it.
    val status = when {
        merged.totalEpisodes > 0 && merged.watchedEpisodes >= merged.totalEpisodes &&
            (local.status == WatchStatus.Completed || imported.status == WatchStatus.Completed) ->
            WatchStatus.Completed
        baseStatus == WatchStatus.PlanToWatch && merged.watchedEpisodes > 0 &&
            (local.status == WatchStatus.Watching || imported.status == WatchStatus.Watching) ->
            WatchStatus.Watching
        else -> baseStatus
    }

    // Tombstones from both sides survive for fields still absent after
    // the merge (newest wins), so a third, older backup cannot resurrect
    // them either. A tombstone whose value is back is dropped, and
    // future timestamps are clamped so they cannot win forever.
    val present = presentDeletedFieldKeys(merged.copy(status = status))
    val tombstones = (local.deletedFields.keys + imported.deletedFields.keys)
        .filter { it !in present }
        .associateWith {
            maxOf(local.deletedFields[it] ?: 0L, imported.deletedFields[it] ?: 0L)
                .coerceAtMost(now)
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
    localAt: Long,
    importedAt: Long,
    now: Long,
    valuesOf: (MediaItem) -> List<String>,
    keyOf: (String) -> String,
    counter: ConflictCounter
): List<String> {
    // Precomputed lowercase sets: per-value linear scans made merge
    // quadratic in tags/alt-titles/lists (hunt10 M3).
    val localValueSet = valuesOf(local).map { it.lowercase() }.toSet()
    val importedValueSet = valuesOf(imported).map { it.lowercase() }.toSet()
    fun survives(
        value: String,
        holder: MediaItem,
        holderAt: Long,
        other: MediaItem,
        otherAt: Long
    ): Boolean {
        val otherSet = if (other === local) localValueSet else importedValueSet
        if (value.lowercase() in otherSet) return true
        val deletedAt = other.deletedFields[keyOf(value)]?.coerceAtMost(now)
        return when {
            deletedAt != null && deletedAt >= holderAt -> {
                counter.deletionsKept++
                false
            }
            deletedAt == null && otherAt > holderAt -> {
                counter.ambiguousKept++
                true
            }
            else -> true
        }
    }
    val keptLocal = valuesOf(local)
        .filter { survives(it, local, localAt, imported, importedAt) }
    val keptImported = valuesOf(imported)
        .filter { survives(it, imported, importedAt, local, localAt) }
    return unionStrings(keptLocal, keptImported)
}

/** Map twin of [mergeValues]; on a shared key the newer side wins. */
private fun <V> mergeMap(
    local: MediaItem,
    imported: MediaItem,
    localAt: Long,
    importedAt: Long,
    now: Long,
    mapOf: (MediaItem) -> Map<String, V>,
    keyOf: (String) -> String,
    counter: ConflictCounter
): Map<String, V> {
    val newer = if (importedAt > localAt) imported else local
    val older = if (newer === local) imported else local
    val newerAt = maxOf(localAt, importedAt)
    val olderAt = minOf(localAt, importedAt)
    val result = LinkedHashMap<String, V>()
    for ((key, value) in mapOf(older)) {
        if (key in mapOf(newer)) continue
        val deletedAt = newer.deletedFields[keyOf(key)]?.coerceAtMost(now)
        when {
            deletedAt != null && deletedAt >= olderAt -> counter.deletionsKept++
            deletedAt == null && newerAt > olderAt -> {
                counter.ambiguousKept++
                result[key] = value
            }
            else -> result[key] = value
        }
    }
    result.putAll(mapOf(newer))
    return result
}

/**
 * Unions seasons and their episode files, honouring removal tombstones:
 * a season/file present on only one side is dropped when the other
 * side tombstoned it after the holder's last edit, kept-and-counted
 * as ambiguous when the other side is simply newer with no tombstone
 * (pre-tombstone removal), and kept silently otherwise. This also runs
 * when one side has no seasons at all — deleting every season locally
 * used to be undone wholesale by the other side's list.
 */
private fun mergeSeasons(
    local: MediaItem,
    imported: MediaItem,
    localAt: Long,
    importedAt: Long,
    now: Long,
    counter: ConflictCounter
): List<Season> {
    fun survives(
        key: String,
        holderAt: Long,
        other: MediaItem,
        otherAt: Long
    ): Boolean {
        val deletedAt = other.deletedFields[key]?.coerceAtMost(now)
        return when {
            deletedAt != null && deletedAt >= holderAt -> {
                counter.deletionsKept++
                false
            }
            deletedAt == null && otherAt > holderAt -> {
                counter.ambiguousKept++
                true
            }
            else -> true
        }
    }

    // Episode files of a season present on both sides: union by number
    // (local file wins a clash — its SAF grant is the one this device
    // holds), minus files the other side tombstoned.
    fun mergeFiles(localSeason: Season, importedSeason: Season): List<EpisodeFile> {
        val localNumbers = localSeason.episodes.map { it.number }.toSet()
        val importedNumbers = importedSeason.episodes.map { it.number }.toSet()
        val keptLocal = localSeason.episodes.filter { file ->
            file.number in importedNumbers || survives(
                DeletedField.episodeFile(localSeason.number, file.number),
                localAt, imported, importedAt
            )
        }
        val keptImported = importedSeason.episodes.filter { file ->
            file.number in localNumbers || survives(
                DeletedField.episodeFile(importedSeason.number, file.number),
                importedAt, local, localAt
            )
        }
        return (keptLocal + keptImported)
            .distinctBy { it.number }
            .sortedBy { it.number }
    }

    // Files of a season present on only one side still honour the
    // other side's per-file tombstones (the season may have been
    // re-added empty after its files were deleted).
    fun filterFiles(
        season: Season,
        holderAt: Long,
        other: MediaItem,
        otherAt: Long
    ): Season = season.copy(
        episodes = season.episodes.filter { file ->
            survives(
                DeletedField.episodeFile(season.number, file.number),
                holderAt, other, otherAt
            )
        }
    )

    fun seasonCorrected(key: String, localValue: Int, importedValue: Int): Int {
        val newerItem = if (importedAt > localAt) imported else local
        val newerValue = if (newerItem === local) localValue else importedValue
        val olderValue = if (newerItem === local) importedValue else localValue
        val olderAt = minOf(localAt, importedAt)
        val deletedAt = newerItem.deletedFields[key]?.coerceAtMost(now)
        return if (deletedAt != null && deletedAt >= olderAt && newerValue < olderValue) {
            counter.deletionsKept++
            newerValue
        } else {
            maxOf(localValue, importedValue)
        }
    }

    val importedByNumber = imported.seasons.associateBy { it.number }
    val localNumbers = local.seasons.map { it.number }.toSet()
    val merged = local.seasons.mapNotNull { season ->
        val other = importedByNumber[season.number]
        if (other == null) {
            if (!survives(
                    DeletedField.seasonRemoved(season.number),
                    localAt, imported, importedAt
                )
            ) {
                null
            } else {
                filterFiles(season, localAt, imported, importedAt)
            }
        } else {
            Season(
                number = season.number,
                currentEp = seasonCorrected(
                    DeletedField.seasonProgress(season.number),
                    season.currentEp, other.currentEp
                ),
                totalEp = seasonCorrected(
                    DeletedField.seasonProgress(season.number) + ":total",
                    season.totalEp, other.totalEp
                ),
                episodes = mergeFiles(season, other)
            )
        }
    }
    val importedOnly = imported.seasons
        .filterNot { it.number in localNumbers }
        .mapNotNull { season ->
            if (!survives(
                    DeletedField.seasonRemoved(season.number),
                    importedAt, local, localAt
                )
            ) {
                null
            } else {
                filterFiles(season, importedAt, local, localAt)
            }
        }
    return (merged + importedOnly).sortedBy { it.number }
}

private fun unionStrings(first: List<String>, second: List<String>): List<String> {
    val seen = first.map { it.lowercase() }.toMutableSet()
    return first + second.filter { seen.add(it.lowercase()) }
}
