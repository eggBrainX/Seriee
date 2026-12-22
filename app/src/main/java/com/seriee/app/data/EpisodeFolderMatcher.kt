package com.seriee.app.data

/**
 * Library-wide offline episode folder matching (issue #408).
 *
 * Pure logic, no Android types: the SAF scan in the UI layer hands over
 * [ScannedEpisodeFile]s (document URI string, display name, path relative
 * to the picked folder) and this object decides which library title /
 * season / episode each file belongs to. Nothing is assigned here —
 * [match] only produces proposals for the confirmation list, and [apply]
 * folds the accepted ones into the library.
 *
 * Filename patterns understood, in priority order:
 *  - `Show.S01E05.1080p.mkv`, `Show - s4e12 - title.mp4`, `Show.S01.E05.mkv`
 *  - `Show 1x02.mkv`
 *  - season folder + episode marker: `Show/Season 2/EP07.mkv`,
 *    `Show/S02/Show - 07.mkv`
 *  - episode-only markers with the show in the name or parent folder:
 *    `Show.EP07.mkv`, `Show/Episode 7.mkv`, `Show - 12.mkv`
 *  - OVA/ONA/OAD/SP specials and explicit `S00E01`: -> season 0
 *  - `Specials/` (or `Season 00/`) folder + `EP01`: -> season 0
 *
 * Title matching is token based against [MediaItem.title] and
 * [MediaItem.altTitles]: an exact token run scores highest, then full
 * containment, then token overlap (Jaccard). A file is only proposed when
 * the best title clears [MIN_SCORE] and beats the runner-up by
 * [MIN_MARGIN]; otherwise it lands in the unmatched list with a reason
 * instead of being guessed onto the wrong show.
 */
object EpisodeFolderMatcher {

    /** One video file found by the folder scan. */
    data class ScannedEpisodeFile(
        val uri: String,
        val displayName: String,
        /** Path below the picked folder, '/'-separated; may be just the name. */
        val relativePath: String
    )

    enum class ProposalState {
        /** Episode has no file yet. */
        New,

        /** Episode already points at this exact file. */
        AlreadyAssigned,

        /** Episode already has a different file; replacing needs explicit opt-in. */
        Conflict
    }

    data class Proposal(
        val itemId: String,
        val itemTitle: String,
        val season: Int,
        val episode: Int,
        val file: ScannedEpisodeFile,
        /** 0..1 title-match confidence. */
        val score: Double,
        val state: ProposalState,
        /**
         * URI the episode pointed at when the scan ran (null = none).
         * [apply] revalidates against it: a conflict the user opted
         * into replaces exactly this file, never a third file that
         * was assigned after the scan.
         */
        val existingUri: String? = null
    )

    enum class UnmatchedReason { NoEpisodeNumber, NoTitleMatch, AmbiguousTitle }

    data class Unmatched(val file: ScannedEpisodeFile, val reason: UnmatchedReason)

    data class Result(
        val proposals: List<Proposal>,
        val unmatched: List<Unmatched>
    )

    const val MIN_SCORE = 0.55
    const val MIN_MARGIN = 0.12

    private val videoExtension =
        Regex("""\.(?:mkv|mp4|avi|mov|m4v|webm|ts|m2ts|wmv|flv|mpg|mpeg|3gp|ogv)$""", RegexOption.IGNORE_CASE)
    private val sxe = Regex("""S(\d{1,3})[^E0-9]*E(\d{1,5})""", RegexOption.IGNORE_CASE)
    private val nxm = Regex("""(?:^|[^0-9])(\d{1,2})x(\d{1,4})(?:[^0-9]|$)""", RegexOption.IGNORE_CASE)
    private val explicitEpisode =
        Regex("""(?:^|[^A-Za-z])E(?:P|PISODE)?\s*0*(\d{1,5})""", RegexOption.IGNORE_CASE)
    // OVA/ONA/OAD/SP specials are season 0 by convention (see
    // MetadataRepository): "AngelBeats-OVA01_720p.mp4" -> (0, 1), never S1E1.
    private val specialsEpisode =
        Regex("""(?:^|[^A-Za-z])(?:OVA|ONA|OAD|SP)\s*0*(\d{1,3})""", RegexOption.IGNORE_CASE)
    // Decimal episode markers (recaps like E13.5 / 18.5) are chronology
    // hints, not main episodes — never propose their integer part.
    private val decimalEpisode = Regex("""(?<!\d)\d{1,4}\.\d(?!\d)""")
    // "Season 2 Episode 7", "Season 2 - 07", "S02 - 07", "2nd Season EP7"
    private val seasonWordEpisode = Regex(
        """(?:season|series)\s*0*(\d{1,3})\b[^0-9]{0,12}?(?:e(?:p|pisode)?\s*)?0*(\d{1,5})\b""",
        RegexOption.IGNORE_CASE
    )
    private val ordinalSeasonEpisode = Regex(
        """(\d{1,3})(?:st|nd|rd|th)\s*(?:season|series)\b[^0-9]{0,12}?(?:e(?:p|pisode)?\s*)?0*(\d{1,5})\b""",
        RegexOption.IGNORE_CASE
    )
    private val sDashEpisode = Regex(
        """(?:^|[^A-Za-z0-9])S0*(\d{1,3})\s*[-._ ]\s*(?:E(?:P|PISODE)?\s*)?0*(\d{1,5})\b""",
        RegexOption.IGNORE_CASE
    )
    // Multi-episode tail after SxxEyy: E06, -E06, -06 (bounded range)
    private val multiEpisodeTail = Regex(
        """^\s*(?:[-._ ]\s*)?(?:E\s*)?0*(\d{1,5})\b""", RegexOption.IGNORE_CASE
    )
    private val seasonFolder =
        Regex("""^(?:season|series|s)\s*0*(\d{1,3})$""", RegexOption.IGNORE_CASE)
    private val specialsFolder =
        Regex("""^(?:specials?|ovas?|onas?)$""", RegexOption.IGNORE_CASE)
    private val bracketGroup = Regex("""\[[^\]]*]|\([^)]*\)""")
    private val separators = Regex("""[._\-+~|]+""")
    private val qualityTokens = setOf(
        "1080p", "720p", "2160p", "480p", "360p", "4k", "x264", "x265", "h264", "h265",
        "hevc", "avc", "web", "webrip", "webdl", "bluray", "bdrip", "hdtv", "aac", "ac3",
        "dts", "hdr", "proper", "repack", "internal", "amzn", "nf", "dsnp", "hmax"
    )

    /** Season/episode parsed from a file name + its relative path, or null. */
    internal fun parseSeasonEpisode(file: ScannedEpisodeFile): Pair<Int, Int>? =
        parseSeasonEpisodes(file).firstOrNull()

    /** All episodes a file covers (multi-episode files yield several). */
    internal fun parseSeasonEpisodes(file: ScannedEpisodeFile): List<Pair<Int, Int>> {
        val name = file.displayName
        fun decimalTailAfter(endIndex: Int): Boolean =
            name.getOrNull(endIndex) == '.' && name.getOrNull(endIndex + 1)?.isDigit() == true
        sxe.find(name)?.let { m ->
            val season = m.groupValues[1].toIntOrNull() ?: return@let
            val first = m.groupValues[2].toIntOrNull() ?: return@let
            if (season >= 0 && first >= 1 && !decimalTailAfter(m.range.last + 1)) {
                val episodes = mutableListOf(first)
                // S01E05E06 / S01E05-E06 / S01E05-06: consume a short
                // chain of further episode numbers right after the marker.
                var rest = name.substring(m.range.last + 1)
                while (episodes.size < 4) {
                    val tail = multiEpisodeTail.find(rest) ?: break
                    val next = tail.groupValues[1].toIntOrNull() ?: break
                    // Only a plausible continuation, not a year/quality.
                    if (next !in (first + 1)..(first + 4)) break
                    episodes += next
                    rest = rest.substring(tail.range.last + 1)
                }
                return episodes.map { season to it }
            }
        }
        for (pattern in listOf(seasonWordEpisode, ordinalSeasonEpisode, sDashEpisode)) {
            pattern.find(name)?.let { m ->
                val season = m.groupValues[1].toIntOrNull() ?: return@let
                val episode = m.groupValues[2].toIntOrNull() ?: return@let
                if (season >= 0 && episode >= 1 && !decimalTailAfter(m.range.last + 1)) return listOf(season to episode)
            }
        }
        nxm.find(name)?.let { m ->
            val season = m.groupValues[1].toIntOrNull() ?: return@let
            val episode = m.groupValues[2].toIntOrNull() ?: return@let
            if (season >= 0 && episode >= 1 && !decimalTailAfter(m.range.last + 1)) return listOf(season to episode)
        }
        specialsEpisode.find(name)?.let { m ->
            val episode = m.groupValues[1].toIntOrNull()
            if (episode != null && episode >= 1 && !decimalTailAfter(m.range.last + 1)) return listOf(0 to episode)
        }
        // Decimal recap markers (13.5, 18.5) reach no main-episode parse:
        // explicit/trailing numbers below must not propose their integer part.
        if (decimalEpisode.containsMatchIn(name)) return emptyList()
        val folderSeason = file.relativePath.split('/')
            .dropLast(1)
            .asReversed()
            .firstNotNullOfOrNull { segment ->
                val s = segment.trim()
                when {
                    specialsFolder.matchEntire(s) != null -> 0
                    else -> seasonFolder.matchEntire(s)?.groupValues?.get(1)?.toIntOrNull()
                }
            }
        val episode = explicitEpisode.find(name)?.groupValues?.get(1)?.toIntOrNull()
            ?: trailingNumber(name)
        if (episode == null || episode < 1) return emptyList()
        return listOf((folderSeason ?: 1) to episode)
    }

    /** Last standalone number token, ignoring years/resolutions/codecs. */
    private fun trailingNumber(name: String): Int? {
        val tokens = tokenize(name)
        return tokens.asReversed().firstNotNullOfOrNull { token ->
            val value = token.toIntOrNull() ?: return@firstNotNullOfOrNull null
            value.takeIf {
                it in 1..99_999 && it !in 1900..2100 &&
                    it !in setOf(360, 480, 540, 576, 720, 1080, 1440, 2160, 4320, 264, 265)
            }
        }
    }

    internal fun tokenize(raw: String): List<String> =
        raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(videoExtension, "")
            .replace(bracketGroup, " ")
            .replace(separators, " ")
            .split(' ')
            // Edge punctuation is not part of the word ("beats!" from
            // "Angel Beats!" must equal the file token "beats").
            .map { it.trim().lowercase().trim { c -> !c.isLetterOrDigit() } }
            .filter {
                it.isNotEmpty() && it !in qualityTokens &&
                    it !in setOf(
                        "mkv", "mp4", "avi", "mov", "m4v", "webm", "ts",
                        "m2ts", "wmv", "flv", "mpg", "mpeg", "3gp", "ogv"
                    )
            }

    /**
     * Candidate title tokens for a file: its own name with the
     * season/episode marker removed, plus parent folder names (show
     * folders are the common layout: `Show Name/Season 1/...`).
     */
    private fun candidateTokens(file: ScannedEpisodeFile): List<String> {
        val cleaned = file.displayName
            .replace(sxe, " ")
            .replace(seasonWordEpisode, " ")
            .replace(ordinalSeasonEpisode, " ")
            .replace(sDashEpisode, " ")
            .replace(nxm, " ")
            .replace(explicitEpisode, " ")
            .replace(specialsEpisode, " ")
        val parents = file.relativePath.split('/').dropLast(1)
            .filter {
                seasonFolder.matchEntire(it.trim()) == null &&
                    specialsFolder.matchEntire(it.trim()) == null
            }
        // Numeric tokens stay: season/episode markers are already stripped
        // above, and dropping short numerics would make numeric-titled
        // shows ("24", "1899") unmatchable from the file side too.
        return tokenize(cleaned) + parents.flatMap { tokenize(it) }
    }

    /**
     * Title tokens for scoring: short numerics (episode/year noise) are
     * dropped — unless that empties the title, i.e. the title itself is
     * numeric ("24", "9-1-1" parts), which must stay matchable.
     */
    internal fun titleTokensOf(title: String): List<String> {
        val raw = tokenize(title)
        // Keep numeric tokens: dropping them collapsed "Show 2" and
        // "Show 3" onto the same title. Only year-like tokens are noise.
        return raw.filter {
            val n = it.toIntOrNull()
            n == null || n !in 1900..2100
        }.ifEmpty { raw }
    }

    /** 0..1 similarity between a library title and the file's tokens. */
    internal fun titleScore(title: String, fileTokens: List<String>): Double =
        titleScoreTokens(titleTokensOf(title), fileTokens)

    internal fun titleScoreTokens(titleTokens: List<String>, fileTokens: List<String>): Double {
        if (titleTokens.isEmpty() || fileTokens.isEmpty()) return 0.0
        // A numeric title token that disagrees with a numeric file
        // token is a sequel mismatch ("Show 2" file, "Show 3" title).
        val titleNumbers = titleTokens.mapNotNull { it.toIntOrNull() }.toSet()
        val fileNumbers = fileTokens.mapNotNull { it.toIntOrNull() }.toSet()
        if (titleNumbers.isNotEmpty() && fileNumbers.isNotEmpty() &&
            titleNumbers.intersect(fileNumbers).isEmpty()
        ) return 0.0
        // Exact contiguous run of the whole title inside the file tokens.
        if (titleTokens.size <= fileTokens.size) {
            for (start in 0..(fileTokens.size - titleTokens.size)) {
                if (fileTokens.subList(start, start + titleTokens.size) == titleTokens) {
                    // A one-word title inside a longer name is usually a
                    // different show ("Dark" in "Dark Matter"): only a
                    // clean/near-clean token set scores as a match.
                    val extra = fileTokens.filterIndexed { index, token ->
                        index !in start until start + titleTokens.size &&
                            token.toIntOrNull() == null
                    }
                    return when {
                        extra.isEmpty() -> 1.0
                        titleTokens.size == 1 -> 0.5
                        else -> 0.92
                    }
                }
            }
        }
        // Joined-token filenames ("AngelBeats-06", or release-group typos
        // like "AnglBeats-06"): the concatenated title as one file token,
        // exact or one edit away. Token overlap alone scores these 0.
        if (titleTokens.size > 1) {
            val joinedTitle = titleTokens.joinToString("")
            val joinedHit = fileTokens.firstOrNull { it == joinedTitle }
            if (joinedHit != null) {
                val extra = fileTokens.filter { it != joinedHit && it.toIntOrNull() == null }
                return if (extra.isEmpty()) 1.0 else 0.92
            }
            if (joinedTitle.length >= 6 &&
                fileTokens.any { it.length >= 6 && editDistance(it, joinedTitle) <= 1 }
            ) {
                return 0.85
            }
        }
        val titleSet = titleTokens.toSet()
        val fileSet = fileTokens.toSet()
        val overlap = titleSet.intersect(fileSet).size
        if (overlap == 0) return 0.0
        if (overlap == titleSet.size) return 0.92 // all title words present, reordered
        val jaccard = overlap.toDouble() / titleSet.union(fileSet).size
        val coverage = overlap.toDouble() / titleSet.size
        return (0.65 * coverage + 0.35 * jaccard).coerceAtMost(0.9)
    }

    /** Levenshtein distance; only the <= 1 verdict is ever used. */
    private fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 1) return 2
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val curr = IntArray(b.length + 1)
            curr[0] = i
            for (j in 1..b.length) {
                curr[j] = minOf(
                    prev[j] + 1,
                    curr[j - 1] + 1,
                    prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                )
            }
            prev = curr
        }
        return prev[b.length]
    }

    /**
     * Matches [files] against [items]. [onProgress] is called with
     * (done, total) after every file — matching is the CPU-heavy
     * files × titles phase, so the caller can show a determinate
     * i/N bar instead of leaving the dialog looking idle. The
     * callback may throw to abort (e.g. CancellationException when
     * the scan dialog is dismissed); the exception propagates.
     */
    fun match(
        files: List<ScannedEpisodeFile>,
        items: List<MediaItem>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result {
        val series = items.filter { it.type == MediaType.Series }
        // Tokenize the library once: scoring is files × titles, and
        // re-tokenizing every title per file dominated the cost.
        val titleTokensByItem: Map<String, List<List<String>>> = series.associate { item ->
            item.id to (listOf(item.title) + item.altTitles).map { titleTokensOf(it) }
        }
        val proposals = mutableListOf<Proposal>()
        val unmatched = mutableListOf<Unmatched>()
        // A SAF provider alias/cycle can hand the same document over
        // more than once; identical URIs are one file, and keeping
        // both produced duplicate proposals/unmatched rows (and
        // duplicate lazy-list keys in the dialog).
        val uniqueFiles = files.distinctBy { it.uri }
        onProgress(0, uniqueFiles.size)
        for ((fileIndex, file) in uniqueFiles.withIndex()) {
            val parsedList = parseSeasonEpisodes(file)
            if (parsedList.isEmpty()) {
                unmatched += Unmatched(file, UnmatchedReason.NoEpisodeNumber)
                onProgress(fileIndex + 1, uniqueFiles.size)
                continue
            }
            val tokens = candidateTokens(file)
            val scored = series.map { item ->
                val best = titleTokensByItem[item.id].orEmpty()
                    .maxOfOrNull { titleScoreTokens(it, tokens) } ?: 0.0
                item to best
            }.sortedByDescending { it.second }
            val best = scored.firstOrNull()
            if (best == null || best.second < MIN_SCORE) {
                unmatched += Unmatched(file, UnmatchedReason.NoTitleMatch)
                onProgress(fileIndex + 1, uniqueFiles.size)
                continue
            }
            val runnerUp = scored.getOrNull(1)?.second ?: 0.0
            if (best.second - runnerUp < MIN_MARGIN && runnerUp >= MIN_SCORE) {
                unmatched += Unmatched(file, UnmatchedReason.AmbiguousTitle)
                onProgress(fileIndex + 1, uniqueFiles.size)
                continue
            }
            val item = best.first
            for ((season, episode) in parsedList) {
                val existing = item.effectiveSeasons
                    .firstOrNull { it.number == season }
                    ?.episodes?.firstOrNull { it.number == episode }
                val state = when {
                    existing == null -> ProposalState.New
                    existing.uri == file.uri -> ProposalState.AlreadyAssigned
                    else -> ProposalState.Conflict
                }
                proposals += Proposal(
                    item.id, item.title, season, episode, file, best.second, state,
                    existingUri = existing?.uri
                )
            }
            onProgress(fileIndex + 1, uniqueFiles.size)
        }
        // One proposal per episode: duplicate files (720p + 1080p copies)
        // must not both default-check as New with apply() silently picking
        // the later one. The best copy (already-assigned file first, then
        // score, then path) keeps its state; the rest become visible
        // Conflicts the user opts into explicitly.
        val deduped = proposals.groupBy { Triple(it.itemId, it.season, it.episode) }
            .values.flatMap { group ->
                if (group.size == 1) {
                    group
                } else {
                    val winner = group.minWithOrNull(
                        compareByDescending<Proposal> { it.state == ProposalState.AlreadyAssigned }
                            .thenByDescending { it.score }
                            .thenBy { it.file.relativePath.lowercase() }
                    )!!
                    group.map {
                        if (it === winner) it else it.copy(state = ProposalState.Conflict)
                    }
                }
            }
        return Result(
            deduped.sortedWith(
                compareBy<Proposal> { it.itemTitle.lowercase() }
                    .thenBy { it.season }.thenBy { it.episode }
            ),
            unmatched.sortedBy { it.file.relativePath.lowercase() }
        )
    }

    /**
     * Folds accepted [proposals] into [items], revalidating every
     * proposal against the library as it is NOW — the scan result
     * may be minutes (or a process-death restore) old:
     *  - an episode already pointing at the proposed file is a
     *    no-op and is not counted;
     *  - a [ProposalState.New] proposal whose episode gained a
     *    different file since the scan is skipped (the user never
     *    saw it as a conflict, so it must not overwrite);
     *  - a [ProposalState.Conflict] proposal replaces only the exact
     *    file shown at scan time ([Proposal.existingUri]); a third
     *    file assigned since is left alone;
     *  - two checked copies for one episode are ambiguous and both
     *    are skipped rather than the later one silently winning;
     *  - a title that is gone (or no longer a series) is skipped.
     * A missing season is created (total grows to cover the episode).
     * Returns the new library and how many episodes actually changed
     * file — never more than the number of distinct episodes.
     */
    fun apply(items: List<MediaItem>, proposals: List<Proposal>): Pair<List<MediaItem>, Int> {
        if (proposals.isEmpty()) return items to 0
        // One decision per episode: identical repeats collapse, two
        // different files for the same episode cancel out.
        val byEpisode = proposals.groupBy { Triple(it.itemId, it.season, it.episode) }
        val accepted = byEpisode.values.mapNotNull { group ->
            val distinctFiles = group.distinctBy { it.file.uri }
            if (distinctFiles.size == 1) distinctFiles.single() else null
        }
        if (accepted.isEmpty()) return items to 0
        val byItem = accepted.groupBy { it.itemId }
        var changed = 0
        val seenItemIds = mutableSetOf<String>()
        val updated = items.map { item ->
            val mine = byItem[item.id] ?: return@map item
            // Duplicate library ids (damaged restore/import): only the
            // first entry is assigned, so one proposal cannot change
            // two titles while counting once.
            if (!seenItemIds.add(item.id)) return@map item
            if (item.type != MediaType.Series) return@map item
            // Flat (no season list) counters are whole-show totals.
            // Materialising them as the active season and then adding
            // another season double-counted progress, so a flat item
            // starts from proposal seasons only and keeps its flat
            // counters as the floor below.
            val wasFlat = item.seasons.isEmpty()
            var seasons = if (wasFlat) emptyList() else item.effectiveSeasons
            var itemChanged = 0
            for (proposal in mine) {
                // A flat item's legacy videoUri is an assigned file
                // too (match() saw it via effectiveSeasons), even
                // though its season rows are built from proposals.
                val currentUri = seasons
                    .firstOrNull { it.number == proposal.season }
                    ?.episodes?.firstOrNull { it.number == proposal.episode }
                    ?.uri
                    ?: if (wasFlat) {
                        item.effectiveSeasons
                            .firstOrNull { it.number == proposal.season }
                            ?.episodes?.firstOrNull { it.number == proposal.episode }
                            ?.uri
                    } else {
                        null
                    }
                val applies = when {
                    // Already this exact file: nothing to do.
                    currentUri == proposal.file.uri -> false
                    // Episode still empty: New, or a conflict whose
                    // file was removed since the scan (the user
                    // explicitly checked this row either way).
                    currentUri == null -> true
                    // A different file is in place now. Replace it
                    // only when that exact file is the conflict the
                    // user opted into at scan time.
                    else -> proposal.state == ProposalState.Conflict &&
                        proposal.existingUri == currentUri
                }
                if (!applies) continue
                val episodeFile = EpisodeFile(
                    number = proposal.episode,
                    uri = proposal.file.uri,
                    displayName = proposal.file.displayName
                )
                val seasonIdx = seasons.indexOfFirst { it.number == proposal.season }
                seasons = if (seasonIdx < 0) {
                    seasons + Season(
                        number = proposal.season,
                        currentEp = 0,
                        totalEp = proposal.episode,
                        episodes = listOf(episodeFile)
                    )
                } else {
                    val season = seasons[seasonIdx]
                    val episodes = (season.episodes.filterNot { it.number == proposal.episode } +
                        episodeFile).sortedBy { it.number }
                    seasons.toMutableList().also {
                        it[seasonIdx] = season.copy(
                            totalEp = maxOf(season.totalEp, proposal.episode),
                            episodes = episodes
                        )
                    }
                }
                itemChanged++
            }
            if (itemChanged == 0) return@map item
            changed += itemChanged
            val sorted = seasons.sortedBy { it.number }
            val seasonWatched =
                sorted.sumOf { it.currentEp.coerceIn(0, it.totalEp.coerceAtLeast(1)) }
            val seasonTotal = sorted.sumOf { it.totalEp.coerceAtLeast(1) }
            val active = sorted.firstOrNull { it.currentEp < it.totalEp } ?: sorted.lastOrNull()
            item.copy(
                seasons = sorted,
                season = if (wasFlat) item.season else active?.number ?: item.season,
                currentEp = if (wasFlat) maxOf(item.currentEp, seasonWatched) else seasonWatched,
                totalEp = if (wasFlat) {
                    maxOf(item.totalEp, seasonTotal).coerceAtLeast(1)
                } else seasonTotal.coerceAtLeast(1),
                updatedAt = System.currentTimeMillis()
            )
        }
        return updated to changed
    }
}
