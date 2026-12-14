package com.seriee.app.data

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure mapping and merge logic for collection imports.
 *
 * Kept free of Android APIs so the whole matrix can be covered by JVM unit
 * tests: `ImportMapperTest` and `ImportMergeTest`.
 */
object ImportMapper {

    const val SOURCE_ANILIST = "AniList"
    const val SOURCE_MAL = "MyAnimeList"
    const val SOURCE_TRAKT = "Trakt"
    const val SOURCE_SIMKL = "Simkl"

    // ---------------------------------------------------------------- mapping

    fun fromAniList(entries: List<AniListEntry>): List<MediaItem> =
        entries.mapNotNull { row ->
            val title = row.title.trim().ifBlank { return@mapNotNull null }
            val movie = row.format.equals("MOVIE", ignoreCase = true)
            val progress = if (movie) {
                if (row.progress > 0) 1 else 0
            } else {
                row.progress.coerceAtLeast(0)
            }
            val total = if (movie) 1 else knownOrOpenTotal(row.totalEpisodes, progress, anilistStatus(row.status))
            val tags = row.genres.cleanTags()
            val description = stripHtml(row.description).ifBlank { row.notes.trim() }
            MediaItem(
                id = stableId(SOURCE_ANILIST, row.id.toString(), title),
                title = title,
                type = if (movie) MediaType.Movie else MediaType.Series,
                status = anilistStatus(row.status),
                poster = row.poster.trim(),
                season = if (movie) 1 else (parseSeasonNumberFromText(title) ?: 1),
                currentEp = if (movie) progress else progress.coerceAtMost(total),
                totalEp = total,
                tags = tags,
                rating = (row.score10 / 2.0).roundToInt().coerceIn(0, 5),
                updatedAt = System.currentTimeMillis(),
                description = description,
                source = SOURCE_ANILIST,
                sourceId = row.id.toString(),
                // AniList entries are per-season: remember which season
                // this entry is so pushes stay accurate (issue #388).
                linkedSeason = if (movie) null
                    else (parseSeasonNumberFromText(title) ?: 1),
                rewatchCount = row.repeatCount.coerceAtLeast(0)
            )
        }

    fun fromMal(entries: List<MalEntry>): List<MediaItem> =
        entries.mapNotNull { row ->
            val title = row.title.trim().ifBlank { return@mapNotNull null }
            val movie = row.type.equals("movie", ignoreCase = true) ||
                row.type.equals("Movie", ignoreCase = true)
            val progress = if (movie) {
                if (row.watchedEpisodes > 0) 1 else 0
            } else {
                row.watchedEpisodes.coerceAtLeast(0)
            }
            val total = if (movie) 1 else knownOrOpenTotal(row.totalEpisodes, progress, malStatus(row.status))
            MediaItem(
                id = stableId(SOURCE_MAL, row.id, title),
                title = title,
                type = if (movie) MediaType.Movie else MediaType.Series,
                status = malStatus(row.status),
                poster = row.image.trim(),
                season = if (movie) 1 else (parseSeasonNumberFromText(title) ?: 1),
                currentEp = if (movie) progress else progress.coerceAtMost(total),
                totalEp = total,
                tags = row.tags.cleanTags(),
                rating = (row.score / 2.0).roundToInt().coerceIn(0, 5),
                updatedAt = System.currentTimeMillis(),
                description = stripHtml(row.comments),
                source = SOURCE_MAL,
                sourceId = row.id
            )
        }

    fun fromTrakt(entries: List<TraktEntry>): List<MediaItem> =
        entries.mapNotNull { row ->
            val title = row.title.trim().ifBlank { return@mapNotNull null }
            val status = traktStatus(row.status)
            val progress = if (row.movie) {
                if (row.progress > 0) 1 else 0
            } else {
                row.progress.coerceAtLeast(0)
            }
            val total = if (row.movie) 1 else knownOrOpenTotal(row.totalEpisodes, progress, status)
            MediaItem(
                id = stableId(SOURCE_TRAKT, row.id.toString(), title),
                title = title,
                type = if (row.movie) MediaType.Movie else MediaType.Series,
                status = status,
                poster = "",
                season = 1,
                currentEp = if (row.movie) progress else progress.coerceAtMost(total),
                totalEp = total,
                tags = row.genres.cleanTags(),
                rating = (row.score10 / 2.0).roundToInt().coerceIn(0, 5),
                updatedAt = System.currentTimeMillis(),
                description = stripHtml(row.description),
                source = SOURCE_TRAKT,
                sourceId = row.id.toString(),
                rewatchCount = row.rewatchCount.coerceAtLeast(0)
            )
        }

    fun fromSimkl(entries: List<SimklEntry>): List<MediaItem> =
        entries.mapNotNull { row ->
            val title = row.title.trim().ifBlank { return@mapNotNull null }
            val status = simklStatus(row.status)
            val progress = if (row.movie) {
                if (row.progress > 0) 1 else 0
            } else {
                row.progress.coerceAtLeast(0)
            }
            val total = if (row.movie) 1 else knownOrOpenTotal(row.totalEpisodes, progress, status)
            MediaItem(
                id = stableId(SOURCE_SIMKL, row.id.toString(), title),
                title = title,
                type = if (row.movie) MediaType.Movie else MediaType.Series,
                status = status,
                poster = row.poster.trim(),
                season = if (row.movie) 1 else (parseSeasonNumberFromText(title) ?: 1),
                currentEp = if (row.movie) progress else progress.coerceAtMost(total),
                totalEp = total,
                rating = (row.score10 / 2.0).roundToInt().coerceIn(0, 5),
                updatedAt = System.currentTimeMillis(),
                source = SOURCE_SIMKL,
                sourceId = row.id.toString()
            )
        }

    fun traktStatus(raw: String?): WatchStatus = when (raw?.trim()?.lowercase()) {
        "watching" -> WatchStatus.Watching
        "completed" -> WatchStatus.Completed
        else -> WatchStatus.PlanToWatch
    }

    fun simklStatus(raw: String?): WatchStatus = when (raw?.trim()?.lowercase()) {
        "watching" -> WatchStatus.Watching
        "completed" -> WatchStatus.Completed
        "hold" -> WatchStatus.OnHold
        // Older Simkl client IDs see "notinteresting" for dropped.
        "dropped", "notinteresting" -> WatchStatus.Dropped
        else -> WatchStatus.PlanToWatch
    }

    fun anilistStatus(raw: String?): WatchStatus = when (raw?.trim()?.uppercase()) {
        "CURRENT", "REPEATING" -> WatchStatus.Watching
        "COMPLETED" -> WatchStatus.Completed
        "PLANNING" -> WatchStatus.PlanToWatch
        "PAUSED" -> WatchStatus.OnHold
        "DROPPED" -> WatchStatus.Dropped
        else -> WatchStatus.PlanToWatch
    }

    fun malStatus(raw: String?): WatchStatus {
        val key = raw.orEmpty().lowercase().filter { it.isLetterOrDigit() }
        // Real MAL exports write my_status as a numeric code:
        // 1 Watching, 2 Completed, 3 On-Hold, 4 Dropped, 6 Plan to Watch.
        return when {
            key == "watching" || key == "current" || key == "repeating" || key == "1" -> WatchStatus.Watching
            key == "completed" || key == "2" -> WatchStatus.Completed
            key == "plantowatch" || key == "planning" || key == "6" -> WatchStatus.PlanToWatch
            key == "onhold" || key == "paused" || key == "3" -> WatchStatus.OnHold
            key == "dropped" || key == "4" -> WatchStatus.Dropped
            else -> WatchStatus.PlanToWatch
        }
    }

    /**
     * Episode total for a mapped entry. AniList/MyAnimeList report 0 when the
     * total is unknown; falling back to the progress alone would make an
     * in-progress season look finished (5/5, 100%, nothing left to advance).
     * An unknown total therefore stays open-ended — one episode beyond the
     * progress — unless the entry is Completed, where the progress is the
     * final count for this user. A later import that knows the real total
     * (or a Completed entry) corrects the placeholder; see [mergeSeasons].
     */
    private fun knownOrOpenTotal(reportedTotal: Int, progress: Int, status: WatchStatus): Int =
        reportedTotal.takeIf { it > 0 }
            ?: if (status == WatchStatus.Completed) progress.coerceAtLeast(1)
               else progress.coerceAtLeast(1) + if (progress > 0) 1 else 0

    // ------------------------------------------------------------------ merge

    /** Computes counts without writing anything; used by the preview step. */
    fun preview(
        imported: List<MediaItem>,
        existing: List<MediaItem>,
        truncated: Boolean = false
    ): ImportPreview {
        val lookup = Lookup(existing)
        val unique = uniqueById(imported)
        val now = System.currentTimeMillis()
        var added = 0
        var updated = 0
        var unchanged = 0
        // Accumulate exactly like merge(): several per-season entries can
        // target the same local item, and scoring each against the
        // original item previewed different updated/unchanged counts
        // than the merge then produced.
        val replaced = HashMap<String, MediaItem>()
        unique.forEach { row ->
            val local = lookup.find(row)
            if (local == null) {
                added++
            } else {
                val base = replaced[local.id] ?: local
                val merged = mergeOne(base, row, now)
                replaced[local.id] = merged
                if (merged.copy(updatedAt = base.updatedAt) == base) unchanged++ else updated++
            }
        }
        return ImportPreview(
            entries = unique,
            total = added + updated + unchanged,
            newCount = added,
            updatedCount = updated,
            unchangedCount = unchanged,
            seriesCount = unique.count { it.type == MediaType.Series },
            movieCount = unique.count { it.type == MediaType.Movie },
            truncated = truncated
        )
    }

    /**
     * Non-destructive merge: progress and totals only grow, status only
     * upgrades (but Completed is reconciled against the merged progress),
     * ratings/descriptions fill blanks, local-only fields survive.
     */
    fun merge(imported: List<MediaItem>, existing: List<MediaItem>): Pair<List<MediaItem>, ImportResult> {
        val lookup = Lookup(existing)
        val now = System.currentTimeMillis()
        val replaced = HashMap<String, MediaItem>()
        val additions = ArrayList<MediaItem>()
        var updated = 0
        var skipped = 0

        uniqueById(imported).forEach { row ->
            val local = lookup.find(row)
            if (local == null) {
                additions.add(row.copy(seasons = normalizeSeasons(row.seasons)))
            } else {
                // AniList/MyAnimeList list one entry per season, and several
                // entries can legitimately target the same local item ("X"
                // and "X Season 2"). Merge each into the accumulated result
                // instead of skipping everything after the first.
                val base = replaced[local.id] ?: local
                val merged = mergeOne(base, row, now)
                replaced[local.id] = merged
                if (merged.copy(updatedAt = base.updatedAt) == base) skipped++ else updated++
            }
        }

        val items = existing.map {
            (replaced[it.id] ?: it).let { item -> item.copy(seasons = normalizeSeasons(item.seasons)) }
        } + additions
        return items to ImportResult(added = additions.size, updated = updated, skipped = skipped)
    }

    fun replace(imported: List<MediaItem>): Pair<List<MediaItem>, ImportResult> {
        val items = uniqueById(imported).map { it.copy(seasons = normalizeSeasons(it.seasons)) }
        return items to ImportResult(added = items.size, updated = 0, skipped = 0)
    }

    private fun mergeOne(local: MediaItem, imported: MediaItem, now: Long): MediaItem {
        val seasonMerge = mergeSeasons(local, imported)
        val mergedCurrent = seasonMerge?.currentEp ?: maxOf(local.currentEp, imported.currentEp)
        var mergedTotal = seasonMerge?.totalEp ?: maxOf(local.totalEp, imported.totalEp)
        if (seasonMerge == null && isPlaceholderTotal(local.totalEp, imported)) {
            // The local total was the open-ended placeholder for an unknown
            // total (progress + 1); a Completed entry settles it.
            mergedTotal = maxOf(mergedCurrent, imported.totalEp)
        }
        val mergedSeasons = seasonMerge?.seasons ?: local.seasons
        val progressChanged = mergedCurrent != local.currentEp ||
            mergedTotal != local.totalEp || mergedSeasons != local.seasons
        return local.copy(
            season = seasonMerge?.activeSeason ?: local.season,
            currentEp = mergedCurrent,
            totalEp = mergedTotal,
            seasons = mergedSeasons,
            status = reconcileStatus(local, imported, mergedSeasons, mergedCurrent, mergedTotal, progressChanged),
            rating = if (local.rating > 0) local.rating else imported.rating,
            description = local.description.ifBlank { imported.description },
            tags = mergeTags(local.tags, imported.tags),
            poster = local.poster.ifBlank { imported.poster },
            source = local.source.ifBlank { imported.source },
            sourceId = local.sourceId.ifBlank { imported.sourceId },
            // Rows here come from an in-app AniList/MAL fetch, so a row that
            // confirms the local linkage (or supplies it whole) re-establishes
            // trust; a backup-restored linkage the fetch does not confirm
            // stays untrusted. A half-empty local linkage (source without
            // id, or id without source) must not become trusted by filling
            // the missing half from a row of another source: that mixes
            // namespaces into an identity no fetch ever confirmed.
            sourceTrusted = when {
                local.source.isNotBlank() && local.sourceId.isNotBlank() ->
                    local.sourceTrusted ||
                        (imported.source.equals(local.source, ignoreCase = true) &&
                            imported.sourceId == local.sourceId)
                local.source.isBlank() && local.sourceId.isBlank() ->
                    imported.source.isNotBlank() && imported.sourceId.isNotBlank()
                else -> false
            },
            // An AniList row that supplies/confirms the linkage also
            // (re)states which season the entry represents (#388); a
            // MAL row never touches the AniList linked season. The same
            // half-empty guard as trust above applies.
            linkedSeason = if (
                imported.source.equals(SOURCE_ANILIST, ignoreCase = true) &&
                ((local.source.isBlank() && local.sourceId.isBlank()) ||
                    (imported.source.equals(local.source, ignoreCase = true) &&
                        imported.sourceId == local.sourceId))
            ) imported.linkedSeason ?: local.linkedSeason else local.linkedSeason,
            rewatchCount = maxOf(local.rewatchCount, imported.rewatchCount),
            altTitles = (local.altTitles + imported.altTitles).distinctBy { it.lowercase() },
            updatedAt = now
        )
    }

    /** Outcome of the season-aware part of a merge; see [mergeSeasons]. */
    private data class SeasonMerge(
        val seasons: List<Season>,
        val currentEp: Int,
        val totalEp: Int,
        val activeSeason: Int
    )

    /**
     * Season-aware part of [mergeOne]. Returns null when the local item does
     * not track a season list (or either side is a movie): the flat max-merge
     * then applies unchanged.
     *
     * AniList/MyAnimeList model one season per entry, so an imported item's
     * flat progress is attributed to its parsed season number; an imported
     * item that itself carries a season list contributes every season. Each
     * contribution raises the matching local season (matched by number) and
     * adds seasons the local item does not track yet, so a re-import can move
     * the season list the UI actually reads instead of only the flat
     * counters. The flat counters are re-derived as the season sums — the
     * invariant [EpisodeProgressRules] maintains — without ever dropping
     * below the plain flat max-merge, so progress still only grows.
     */
    private fun mergeSeasons(local: MediaItem, imported: MediaItem): SeasonMerge? {
        if (local.type != MediaType.Series || local.seasons.isEmpty()) return null
        if (imported.type != MediaType.Series) return null

        val contributions = if (imported.seasons.isNotEmpty()) {
            normalizeSeasons(imported.seasons).map { Triple(it.number, it.currentEp, it.totalEp) }
        } else {
            listOf(Triple(imported.season, imported.currentEp, imported.totalEp))
        }

        // Normalize first (issue #193): duplicate local seasons must merge
        // before contributions are applied, or only the first duplicate
        // would be raised and the counters would double-count the rest.
        val merged = normalizeSeasons(local.seasons).toMutableList()
        var settledPlaceholder = false
        contributions.forEach { (number, importedCurrent, importedTotal) ->
            val seasonNumber = number.coerceAtLeast(1)
            val total = importedTotal.coerceAtLeast(1)
            val current = importedCurrent.coerceIn(0, total)
            val index = merged.indexOfFirst { it.number == seasonNumber }
            if (index >= 0) {
                val season = merged[index]
                val newTotal = if (isPlaceholderTotal(season.totalEp, imported) &&
                    imported.seasons.isEmpty() && seasonNumber == imported.season
                ) {
                    // Retire the unknown-total placeholder; see
                    // knownOrOpenTotal. Only the flat per-season entry this
                    // contribution came from can settle it.
                    settledPlaceholder = true
                    maxOf(current, season.currentEp).coerceAtLeast(1)
                } else {
                    maxOf(season.totalEp, total).coerceAtLeast(1)
                }
                merged[index] = season.copy(
                    currentEp = maxOf(season.currentEp, current).coerceIn(0, newTotal),
                    totalEp = newTotal
                )
            } else {
                // A season born from an in-progress entry whose total was
                // unknown arrives as current == total; keep it open-ended
                // so it is not born finished (see knownOrOpenTotal).
                val newTotal = if (imported.status != WatchStatus.Completed &&
                    current > 0 && current >= total
                ) total + 1 else total
                merged.add(Season(number = seasonNumber, currentEp = current, totalEp = newTotal))
            }
        }
        val seasons = normalizeSeasons(merged)
        val watched = seasons.sumOf { it.currentEp.coerceIn(0, it.totalEp.coerceAtLeast(1)) }
        val total = seasons.sumOf { it.totalEp.coerceAtLeast(1) }
        // Preserve the user's active season while it is unfinished (they
        // may be rewatching season 2 while a season-1 entry imports);
        // only advance once the active season is complete.
        val localActive = seasons.firstOrNull { it.number == local.season }
        val active = when {
            localActive != null && localActive.currentEp < localActive.totalEp -> localActive
            else -> seasons.firstOrNull {
                it.number > local.season && it.currentEp < it.totalEp
            } ?: seasons.firstOrNull { it.currentEp < it.totalEp } ?: seasons.last()
        }
        val flatTotal = maxOf(maxOf(local.totalEp, imported.totalEp), total)
        // Settling the placeholder also retires it from the flat total
        // when the flat total was just the season sum plus that episode.
        val settledTotal = if (settledPlaceholder && flatTotal == total + 1) total else flatTotal
        return SeasonMerge(
            seasons = seasons,
            // Never let the flat counter exceed the flat total: the plain
            // max-merge could keep a legacy flat current above the season
            // sum, breaking the invariant EpisodeProgressRules maintains.
            currentEp = maxOf(maxOf(local.currentEp, imported.currentEp), watched)
                .coerceAtMost(settledTotal),
            totalEp = settledTotal,
            activeSeason = active.number
        )
    }

    private fun upgradeStatus(local: WatchStatus, imported: WatchStatus): WatchStatus =
        if (statusRank(imported) > statusRank(local)) imported else local

    /**
     * Status after a merge. Upgrades still only move up, but Completed must
     * agree with the merged progress: when the merge grows the total (or
     * adds a season) past what was watched, or a Completed single-season
     * entry lands on an item whose other seasons are unfinished, the item
     * goes back to Watching instead of dropping out of the continue-watching
     * flow with unwatched episodes. A Completed item the merge does not
     * touch keeps its status even if its counters were never tracked.
     */
    private fun reconcileStatus(
        local: MediaItem,
        imported: MediaItem,
        mergedSeasons: List<Season>,
        mergedCurrent: Int,
        mergedTotal: Int,
        progressChanged: Boolean
    ): WatchStatus {
        val upgraded = upgradeStatus(local.status, imported.status)
        if (upgraded != WatchStatus.Completed) return upgraded
        val watched: Int
        val total: Int
        if (mergedSeasons.isNotEmpty() && local.type == MediaType.Series) {
            watched = mergedSeasons.sumOf { it.currentEp.coerceIn(0, it.totalEp.coerceAtLeast(1)) }
            total = mergedSeasons.sumOf { it.totalEp.coerceAtLeast(1) }
        } else {
            watched = mergedCurrent
            total = mergedTotal
        }
        val newlyCompleted = local.status != WatchStatus.Completed
        return if (watched < total && (progressChanged || newlyCompleted)) {
            WatchStatus.Watching
        } else {
            upgraded
        }
    }

    /**
     * True when [localTotal] is exactly the open-ended placeholder
     * [knownOrOpenTotal] writes for an unknown total and the imported entry
     * now reports the season Completed at that progress, so the placeholder
     * episode can be retired instead of keeping the item unfinished forever.
     */
    private fun isPlaceholderTotal(localTotal: Int, imported: MediaItem): Boolean =
        imported.status == WatchStatus.Completed &&
            imported.currentEp > 0 &&
            imported.currentEp >= imported.totalEp &&
            localTotal == imported.currentEp + 1

    private fun statusRank(status: WatchStatus): Int = when (status) {
        WatchStatus.PlanToWatch -> 0
        WatchStatus.OnHold -> 1
        WatchStatus.Dropped -> 1
        WatchStatus.Watching -> 2
        WatchStatus.ComingSoon -> 2
        WatchStatus.Completed -> 3
    }

    private class Lookup(existing: List<MediaItem>) {
        // Ambiguity-guarded like the title lookup below: when two local
        // items carry the same (source, sourceId) — e.g. a duplicated entry
        // from a restored backup — the source key maps to null instead of
        // silently last-winning, so the import falls through to the title
        // lookup (which may still disambiguate) or is added as new rather
        // than merging into an arbitrary one of the duplicates.
        private val bySource: Map<Pair<String, String>, List<MediaItem>> = existing
            .filter { it.sourceId.isNotBlank() }
            .groupBy { it.source.trim().lowercase() to it.sourceId.trim() }
        private val byTitle = existing.groupBy { normalize(it.title) to it.type }
        // Alternate titles (romaji/native/synonyms, or the original name
        // of a locally renamed title) so a re-import still recognises it
        // instead of adding a duplicate.
        private val byAltTitle: Map<Pair<String, MediaType>, List<MediaItem>> = existing
            .flatMap { item -> item.altTitles.map { normalize(it) to item } }
            .filter { it.first.isNotEmpty() }
            .groupBy({ it.first to it.second.type }, { it.second })
            .mapValues { (_, matches) -> matches.distinctBy { it.id } }

        fun find(imported: MediaItem): MediaItem? {
            if (imported.sourceId.isNotBlank()) {
                val key = imported.source.trim().lowercase() to imported.sourceId.trim()
                val matches = bySource[key].orEmpty()
                // A single match wins regardless of type (the user may
                // have reclassified it). Several matches happen when ids
                // collide across namespaces (TMDB movie vs TV share the
                // numeric space) or a backup duplicated an entry: only a
                // unique type match may claim the import.
                if (matches.size == 1) return matches.single()
                matches.filter { it.type == imported.type }.singleOrNull()?.let { return it }
            }
            val titleKey = normalize(imported.title)
            if (titleKey.isEmpty()) return null
            titleCandidate(imported, titleKey)?.let { return it }
            byAltTitle[titleKey to imported.type]
                ?.filter { titleFallbackAllowed(it, imported) }
                ?.singleOrNull()?.let { return it }
            return findByBaseTitle(imported, titleKey)
        }

        private fun titleCandidate(imported: MediaItem, titleKey: String): MediaItem? =
            byTitle[titleKey to imported.type]
                ?.filter { titleFallbackAllowed(it, imported) }
                ?.singleOrNull()

        /**
         * The title fallback must not merge a remake/reboot into the old
         * entry: when both sides carry ids from the *same* source and
         * they differ, they are different entries even if the title
         * matches. Cross-source ids (AniList import vs MAL linkage) and
         * missing ids keep the fallback. So does an *untrusted* local
         * linkage (arrived in a backup, #173): its id may simply be
         * wrong, and the title match is the recovery path — trust is
         * still only restored when the row confirms the id.
         */
        private fun titleFallbackAllowed(local: MediaItem, imported: MediaItem): Boolean {
            if (local.sourceId.isBlank() || imported.sourceId.isBlank()) return true
            if (!local.sourceTrusted) return true
            if (!local.source.equals(imported.source, ignoreCase = true)) return true
            return local.sourceId.trim() == imported.sourceId.trim()
        }

        /**
         * AniList/MyAnimeList model one season per entry, titled e.g.
         * "X Season 2", while the local multi-season item is usually just
         * "X". Without this fallback the per-season entry never matches and
         * is added as a duplicate, so the season-aware merge never runs.
         * The fallback is deliberately narrow: the imported title must carry
         * a parsed season marker, exactly one local item may carry the base
         * title (the #141 ambiguity guard), and that item must already track
         * the imported season.
         */
        private fun findByBaseTitle(imported: MediaItem, titleKey: String): MediaItem? {
            if (imported.type != MediaType.Series) return null
            val seasonNumber = parseSeasonNumberFromText(imported.title) ?: return null
            val baseKey = baseTitleKey(imported.title)
            if (baseKey.isEmpty() || baseKey == titleKey) return null
            val candidate = titleCandidate(imported, baseKey)
                ?: byAltTitle[baseKey to imported.type]
                    ?.filter { titleFallbackAllowed(it, imported) }
                    ?.singleOrNull()
                ?: return null
            val tracksSeason = candidate.effectiveSeasons.any { it.number == seasonNumber }
            return candidate.takeIf { tracksSeason }
        }
    }

    // ---------------------------------------------------------------- helpers

    fun normalize(title: String): String =
        title.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()

    // Season markers parseSeasonNumberFromText recognises; stripped to get
    // the base title of a per-season entry ("X Season 2" -> "x").
    private val SEASON_MARKERS = listOf(
        Regex("""\b0*\d{1,2}(?:st|nd|rd|th)\s*season\b""", RegexOption.IGNORE_CASE),
        Regex("""\bseason\s*[-:=]?\s*0*\d{1,2}\b""", RegexOption.IGNORE_CASE),
        Regex("""\bseason\s*[-:=]?\s*(?:viii|vii|vi|iv|ix|iii|ii|x|v|i)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bpart\s*[-:=]?\s*0*\d{1,2}\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:^|[\s\-:])S0*\d{1,2}(?=$|[\s\-:.])""", RegexOption.IGNORE_CASE)
    )

    private fun baseTitleKey(title: String): String {
        var stripped = title
        SEASON_MARKERS.forEach { stripped = it.replace(stripped, " ") }
        return normalize(stripped)
    }

    private fun stableId(source: String, sourceId: String, title: String): String {
        val prefix = when (source) {
            SOURCE_ANILIST -> "anilist"
            SOURCE_TRAKT -> "trakt"
            SOURCE_SIMKL -> "simkl"
            else -> "mal"
        }
        // abs(Int.MIN_VALUE) is still negative, so widen before taking the
        // absolute value; otherwise one title would yield a "-" id.
        val key = sourceId.trim().ifBlank { abs(title.lowercase().hashCode().toLong()).toString() }
        return "$prefix-$key"
    }

    private fun uniqueById(items: List<MediaItem>): List<MediaItem> {
        val seen = HashSet<String>()
        return items.filter { seen.add(it.id) }
    }

    private fun splitTags(raw: String): List<String> =
        raw.split(',', ';', '|').map { it.trim() }.filter { it.isNotEmpty() }

    private fun List<String>.cleanTags(): List<String> {
        val seen = HashSet<String>()
        return map { it.trim() }
            .filter { it.isNotEmpty() && seen.add(it.lowercase()) }
            .take(8)
    }

    /**
     * Tag union for a merge. The 8-tag cap in [cleanTags] is for imported
     * genre lists; applying it to the union silently deleted local tags
     * beyond the eighth on every re-import. Local tags are preserved in
     * full, imported tags are capped, then the union is deduped.
     */
    private fun mergeTags(local: List<String>, imported: List<String>): List<String> {
        val seen = HashSet<String>()
        return (local + imported.cleanTags())
            .map { it.trim() }
            .filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    /** Minimal HTML stripping for AniList descriptions (`<br>`, entities). */
    fun stripHtml(html: String?): String {
        if (html.isNullOrBlank()) return ""
        return html
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
