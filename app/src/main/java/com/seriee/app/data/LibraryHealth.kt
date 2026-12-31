package com.seriee.app.data

/**
 * Library health check (issue #407): pure detection + repair over the
 * in-memory library, so every rule is unit-testable without Android.
 *
 * File-system facts are injected as predicates by the caller:
 * [analyzeLibraryHealth]'s `localPosterExists` answers for `posters/…`
 * paths and `episodeFileReadable` for SAF `content://` URIs (null =
 * cannot tell, e.g. a transient provider error — never reported as
 * broken on a guess). Nothing here mutates anything: the UI shows the
 * findings and only applies a fix after the user confirms it.
 */

enum class HealthIssueKind {
    DuplicateTitle,
    MissingPoster,
    BrokenPoster,
    ProgressOverTotal,
    OrphanLinkage,
    BrokenEpisodeFile,
    EmptySeason,
    StaleAiring,
    UnratedCompleted,
    StatusMismatch,
    OrphanEpisodeData
}

/**
 * One finding. [itemIds] holds one title, except duplicates which hold
 * the whole group (first id = the copy a merge keeps). [count] carries
 * the size of the problem where that is meaningful (broken files,
 * orphan entries, duplicate copies) for the UI copy.
 */
data class HealthIssue(
    val kind: HealthIssueKind,
    val itemIds: List<String>,
    val count: Int = 1
) {
    val primaryId: String get() = itemIds.first()
}

/** Next episode this far in the past with no refresh = stale airing. */
internal const val STALE_NEXT_AIR_MS = 7L * 86_400_000L

/** Airing fields not refreshed for this long = stale airing. */
internal const val STALE_AIRING_CHECK_MS = 30L * 86_400_000L

private fun normalizedTitle(title: String): String =
    title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

private fun linkageKey(item: MediaItem): String? =
    if (item.source.isNotBlank() && item.sourceId.isNotBlank()) {
        "${item.source.lowercase()}|${item.type}|${item.sourceId.trim().lowercase()}"
    } else {
        null
    }

/**
 * Which season(s) an entry represents, for duplicate detection.
 * Entries kept per season (a Season 1 entry next to a Season 2 entry
 * with the same base title, or two AniList entries distinguished only
 * by [MediaItem.linkedSeason]) are NOT duplicates of each other, and
 * proposing their merge would delete one season entry. The identity
 * is deliberately exact — same season rows and same linked season —
 * so health never proposes a destructive merge on a guess; a copy
 * whose season rows differ is simply not flagged here.
 */
private fun seasonIdentity(item: MediaItem): String =
    if (item.type == MediaType.Movie) {
        "movie"
    } else {
        val seasons = item.effectiveSeasons.map { it.number }.distinct().sorted()
        // Canonicalise the single-season case (hunt8 C8): an entry
        // holding only Season 1 with no linked season and its copy
        // linked to Season 1 represent the same season, so they are
        // duplicates. Multi-season vs single-season stays distinct —
        // health never proposes that destructive merge on a guess.
        val linked = item.linkedSeason ?: seasons.singleOrNull()
        "s${seasons.joinToString(",")}|linked=${linked ?: "-"}"
    }

/** A poster value the app can actually render: remote http(s) or a local path. */
internal fun isRenderablePosterForm(poster: String): Boolean {
    val trimmed = poster.trim()
    return trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true) ||
        PosterStore.isLocalPath(trimmed)
}

fun analyzeLibraryHealth(
    items: List<MediaItem>,
    now: Long = System.currentTimeMillis(),
    localPosterExists: (String) -> Boolean = { true },
    episodeFileReadable: (String) -> Boolean? = { null }
): List<HealthIssue> {
    val issues = mutableListOf<HealthIssue>()

    // Duplicates: same normalized title + type + season identity, or
    // same source linkage + season identity. Groups from the two
    // rules are reported separately and are NEVER unioned
    // transitively: A duplicating B by title and B duplicating C by
    // linkage does not make A and C duplicates, and one merge must
    // not delete an entry that only connects through an intermediary.
    // Overlapping findings resolve one merge at a time — the dialog
    // rescans after each fix. Only the exact same member set found
    // by both rules is reported once.
    val duplicateGroups = mutableListOf<List<MediaItem>>()
    val seenGroupIds = mutableSetOf<Set<String>>()
    fun addGroup(group: List<MediaItem>) {
        val distinct = group.distinctBy { it.id }
        if (distinct.size < 2) return
        if (seenGroupIds.add(distinct.map { it.id }.toSet())) {
            duplicateGroups += distinct
        }
    }
    // Symbol-only titles ("!!!", "???") normalize to "" and must not
    // be reported as duplicates of each other.
    items.filter { normalizedTitle(it.title).isNotEmpty() }
        .groupBy { "${normalizedTitle(it.title)}|${it.type}|${seasonIdentity(it)}" }
        .values.forEach(::addGroup)
    items.mapNotNull { item -> linkageKey(item)?.let { it to item } }
        .groupBy({ (key, item) -> "$key|${seasonIdentity(item)}" }, { it.second })
        .values.forEach(::addGroup)
    duplicateGroups.forEach { group ->
        // Keep the copy with the most progress (then most recently
        // touched) as the merge survivor.
        val sorted = group.sortedWith(
            compareByDescending<MediaItem> { it.watchedEpisodes }
                .thenByDescending { it.updatedAt }
        )
        issues += HealthIssue(
            HealthIssueKind.DuplicateTitle,
            sorted.map { it.id },
            count = sorted.size
        )
    }

    for (item in items) {
        // Poster.
        when {
            item.poster.isBlank() ->
                issues += HealthIssue(HealthIssueKind.MissingPoster, listOf(item.id))
            !isRenderablePosterForm(item.poster) ->
                issues += HealthIssue(HealthIssueKind.BrokenPoster, listOf(item.id))
            PosterStore.isLocalPath(item.poster.trim()) &&
                !localPosterExists(item.poster.trim()) ->
                issues += HealthIssue(HealthIssueKind.BrokenPoster, listOf(item.id))
        }

        // Progress beyond a known total (season or flat counters).
        val seasonOver = item.seasons.any { it.totalEp > 0 && it.currentEp > it.totalEp }
        val flatOver = item.type != MediaType.Movie &&
            item.totalEp > 0 && item.currentEp > item.totalEp && item.seasons.isEmpty()
        if (seasonOver || flatOver) {
            issues += HealthIssue(HealthIssueKind.ProgressOverTotal, listOf(item.id))
        }

        // Source linkage that cannot drive sync/refresh safely: only
        // a half-empty pair. A full but untrusted linkage is the
        // deliberate post-restore state (#173) awaiting re-confirmation
        // by re-import — reporting it here made the one-tap unlink
        // destroy exactly the linkage that recovery path needs.
        val halfLinkage = item.source.isBlank() != item.sourceId.isBlank()
        if (halfLinkage) {
            issues += HealthIssue(HealthIssueKind.OrphanLinkage, listOf(item.id))
        }

        // Episode files whose SAF grant/file is gone.
        val brokenFiles = item.effectiveSeasons
            .flatMap { it.episodes }
            .count { episodeFileReadable(it.uri) == false }
        val brokenVideo = if (item.videoUri.isNotBlank() &&
            episodeFileReadable(item.videoUri) == false
        ) {
            1
        } else {
            0
        }
        if (brokenFiles + brokenVideo > 0) {
            issues += HealthIssue(
                HealthIssueKind.BrokenEpisodeFile,
                listOf(item.id),
                count = brokenFiles + brokenVideo
            )
        }

        // Empty (zero-total) or duplicated season rows.
        if (item.type != MediaType.Movie && item.seasons.isNotEmpty()) {
            val empty = item.seasons.count { it.totalEp <= 0 }
            val duplicated = item.seasons.size -
                item.seasons.map { it.number.coerceAtLeast(1) }.distinct().size
            if (empty + duplicated > 0) {
                issues += HealthIssue(
                    HealthIssueKind.EmptySeason,
                    listOf(item.id),
                    count = empty + duplicated
                )
            }
        }

        // Airing data that stopped moving.
        val nextAirStale = item.airing && item.nextAirAt != null &&
            item.nextAirAt < now - STALE_NEXT_AIR_MS &&
            item.status != WatchStatus.Completed && item.status != WatchStatus.Dropped
        val checkStale = item.airing && item.airingCheckedAt in 1 until (now - STALE_AIRING_CHECK_MS) &&
            item.status != WatchStatus.Completed && item.status != WatchStatus.Dropped
        if (nextAirStale || checkStale) {
            issues += HealthIssue(HealthIssueKind.StaleAiring, listOf(item.id))
        }

        if (item.status == WatchStatus.Completed && item.rating == 0) {
            issues += HealthIssue(HealthIssueKind.UnratedCompleted, listOf(item.id))
        }

        val statusMismatch = when (item.status) {
            WatchStatus.Completed ->
                item.totalEpisodes > 0 && item.watchedEpisodes < item.totalEpisodes
            WatchStatus.PlanToWatch, WatchStatus.ComingSoon ->
                item.watchedEpisodes > 0
            else -> false
        }
        if (statusMismatch) {
            issues += HealthIssue(HealthIssueKind.StatusMismatch, listOf(item.id))
        }

        // Ratings/notes pointing at seasons/episodes that no longer exist.
        val pruned = item.pruneEpisodeData()
        val orphanCount =
            (item.episodeRatings.size - pruned.episodeRatings.size) +
                (item.episodeNotes.size - pruned.episodeNotes.size) +
                (item.seasonRatings.size - pruned.seasonRatings.size)
        if (orphanCount > 0) {
            issues += HealthIssue(
                HealthIssueKind.OrphanEpisodeData,
                listOf(item.id),
                count = orphanCount
            )
        }
    }

    return issues.sortedWith(
        compareBy<HealthIssue> { it.kind.ordinal }
            .thenBy { issue ->
                items.firstOrNull { it.id == issue.primaryId }?.title?.lowercase().orEmpty()
            }
    )
}

/**
 * True when [kind] still applies to [item] as it stands now (hunt8
 * C3). A repair recomputed after the title changed mid-repair must
 * revalidate first: a manual fix made during attempt 1 (a good poster
 * set, a source relinked, airing fields refreshed) must not be undone
 * by attempt 2 clearing/unlinking the fresh values. Detection is the
 * same [analyzeLibraryHealth] the finding came from, scoped to the
 * one title (duplicates are list-level and never apply here).
 */
fun healthIssueStillApplies(
    item: MediaItem,
    kind: HealthIssueKind,
    now: Long = System.currentTimeMillis(),
    localPosterExists: (String) -> Boolean = { true },
    episodeFileReadable: (String) -> Boolean? = { null }
): Boolean = analyzeLibraryHealth(
    items = listOf(item),
    now = now,
    localPosterExists = localPosterExists,
    episodeFileReadable = episodeFileReadable
).any { it.kind == kind && it.primaryId == item.id }

// --- Repairs -------------------------------------------------------------
// Each returns the repaired item (or list); the caller commits only
// after user confirmation. Repairs never invent data: they merge,
// clamp, clear or drop the broken reference.

/**
 * Merges a duplicate group into its first member using the same
 * field-wise merge as merge-restore (furthest progress, unioned
 * tags/lists/notes/ratings/files), keeping the survivor's id and
 * position. Other copies are removed.
 */
fun mergeDuplicateGroup(items: List<MediaItem>, groupIds: List<String>): List<MediaItem> {
    val group = groupIds.distinct()
        .mapNotNull { id -> items.firstOrNull { it.id == id } }
    if (group.size < 2) return items
    // Backstop for a stale confirmation: never merge entries that
    // represent different seasons, whatever the caller believed when
    // the finding was produced.
    if (group.map { seasonIdentity(it) }.distinct().size > 1) return items
    val survivor = group.drop(1).fold(group.first()) { acc, other ->
        val merged = mergeBackupItem(acc, other).items.single()
        // Fields merge-restore takes wholesale from the newer copy
        // must union here instead: dropping the other copy must not
        // silently lose its reminder/mute/collection/poster-language,
        // and the active season must point at a surviving season row.
        merged.copy(
            id = acc.id,
            reminderEnabled = acc.reminderEnabled || other.reminderEnabled,
            reminderOptOut = acc.reminderOptOut && other.reminderOptOut &&
                !acc.reminderEnabled && !other.reminderEnabled,
            notificationsMuted = acc.notificationsMuted || other.notificationsMuted,
            collection = acc.collection.ifBlank { other.collection },
            posterLanguage = acc.posterLanguage ?: other.posterLanguage,
            season = when {
                merged.seasons.any { it.number == acc.season } -> acc.season
                merged.seasons.any { it.number == other.season } -> other.season
                else -> merged.seasons.firstOrNull()?.number ?: acc.season
            }
        )
    }
    val removed = group.drop(1).map { it.id }.toSet()
    return items.mapNotNull { item ->
        when {
            item.id == survivor.id -> survivor
            item.id in removed -> null
            else -> item
        }
    }
}

/** Clamps every progress counter to its known total. */
fun clampProgress(item: MediaItem): MediaItem {
    val seasons = item.seasons.map { season ->
        if (season.totalEp > 0) {
            season.copy(currentEp = season.currentEp.coerceIn(0, season.totalEp))
        } else {
            season.copy(currentEp = season.currentEp.coerceAtLeast(0))
        }
    }
    val flatCurrent = when {
        seasons.isNotEmpty() -> seasons.sumOf { it.currentEp }
        item.totalEp > 0 -> item.currentEp.coerceIn(0, item.totalEp)
        else -> item.currentEp.coerceAtLeast(0)
    }
    val flatTotal = if (seasons.isNotEmpty()) {
        seasons.sumOf { it.totalEp.coerceAtLeast(0) }.coerceAtLeast(1)
    } else {
        item.totalEp
    }
    return item.copy(seasons = seasons, currentEp = flatCurrent, totalEp = flatTotal)
}

/** Drops the source linkage so sync/refresh stop trusting it. */
fun unlinkSource(item: MediaItem): MediaItem =
    item.copy(source = "", sourceId = "", sourceTrusted = true, linkedSeason = null)

/** Removes episode-file references the predicate reports unreadable. */
fun removeBrokenEpisodeFiles(
    item: MediaItem,
    episodeFileReadable: (String) -> Boolean?
): MediaItem {
    val seasons = item.seasons.map { season ->
        season.copy(episodes = season.episodes.filter { episodeFileReadable(it.uri) != false })
    }
    val videoGone = item.videoUri.isNotBlank() && episodeFileReadable(item.videoUri) == false
    return item.copy(
        seasons = seasons,
        videoUri = if (videoGone) "" else item.videoUri,
        videoPath = if (videoGone) "" else item.videoPath
    )
}

/**
 * Drops zero-total seasons and merges duplicated season numbers.
 * Progress/files on a dropped empty season are folded into the
 * surviving season of the same number when there is one; a lone empty
 * season is removed only when other seasons remain (a title always
 * keeps at least one season row here).
 */
fun repairSeasons(item: MediaItem): MediaItem {
    if (item.seasons.isEmpty()) return item
    val normalized = normalizeSeasons(item.seasons)
    // A zero-total season that carries progress or episode files is
    // not empty: repair its total from what it holds instead of
    // dropping the progress/files with the row. Only a season with
    // nothing in it is removed.
    val kept = normalized.mapNotNull { season ->
        when {
            season.totalEp > 0 -> season
            season.currentEp > 0 || season.episodes.isNotEmpty() -> season.copy(
                totalEp = maxOf(
                    season.currentEp,
                    season.episodes.maxOfOrNull { it.number } ?: 0,
                    1
                )
            )
            else -> null
        }
    }
    val repaired = when {
        kept.isNotEmpty() -> kept
        normalized.isNotEmpty() -> listOf(normalized.first().copy(totalEp = 1))
        else -> item.seasons
    }.map { season ->
        season.copy(currentEp = season.currentEp.coerceIn(0, season.totalEp.coerceAtLeast(1)))
    }
    // Flat counters and pointers follow the repaired rows, so the
    // title never keeps totals/active/linked seasons that no longer
    // exist.
    return item.copy(
        seasons = repaired,
        currentEp = repaired.sumOf { it.currentEp },
        totalEp = repaired.sumOf { it.totalEp }.coerceAtLeast(1),
        season = if (repaired.any { it.number == item.season }) item.season
            else repaired.first().number,
        linkedSeason = item.linkedSeason?.takeIf { linked ->
            repaired.any { it.number == linked }
        }
    )
}

/** Clears airing fields that no longer describe reality. */
fun clearStaleAiring(item: MediaItem): MediaItem = item.copy(
    airing = false,
    nextEpisode = null,
    nextEpisodeSeason = null,
    nextAirAt = null,
    airingCheckedAt = 0L
)

/** Applies the one-tap repair for [kind] to [item], if one exists. */
fun repairHealthIssue(
    item: MediaItem,
    kind: HealthIssueKind,
    episodeFileReadable: (String) -> Boolean? = { null }
): MediaItem = when (kind) {
    HealthIssueKind.BrokenPoster -> item.copy(poster = "")
    HealthIssueKind.ProgressOverTotal -> clampProgress(item)
    HealthIssueKind.OrphanLinkage -> unlinkSource(item)
    HealthIssueKind.BrokenEpisodeFile -> removeBrokenEpisodeFiles(item, episodeFileReadable)
    HealthIssueKind.EmptySeason -> repairSeasons(item)
    HealthIssueKind.StaleAiring -> clearStaleAiring(item)
    HealthIssueKind.OrphanEpisodeData -> item.pruneEpisodeData()
    // Duplicates merge at list level; missing poster refetches;
    // unrated/status mismatch are the user's call in the detail sheet.
    HealthIssueKind.DuplicateTitle,
    HealthIssueKind.MissingPoster,
    HealthIssueKind.UnratedCompleted,
    HealthIssueKind.StatusMismatch -> item
}
