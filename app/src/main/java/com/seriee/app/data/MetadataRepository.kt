package com.seriee.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale

data class StreamCandidate(val name: String, val url: String)

private val ROMAN_SEASONS = mapOf(
    "i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5,
    "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10
)

/**
 * Sequel number for an entry. A named season ("Season N", "Nth Season",
 * roman numerals) anywhere wins over a bare split-cour "Part M": the title
 * is checked first, then the synonyms (AniList often names the season only
 * there), then the query. The part number is only the fallback.
 */
internal fun detectSeasonNumber(title: String?, synonyms: List<String>, query: String?): Int? {
    // Hunt9 #18: the search QUERY must not label a result — searching
    // "…Season 2" mislabelled a Season 1 hit. Only the entry's own
    // title/synonyms carry its season identity.
    val texts = listOfNotNull(title) + synonyms
    for (text in texts) parseExplicitSeasonNumber(text)?.let { return it }
    for (text in texts) parseSeasonNumberFromText(text)?.let { return it }
    return null
}

/** Named season only ("Season N", "Nth Season", roman), without the "Part M" fallback. */
private fun parseExplicitSeasonNumber(text: String): Int? {
    fun num(s: String?): Int? = s?.toIntOrNull()?.takeIf { it in 1..50 }
    fun roman(s: String?): Int? = s?.lowercase()?.let { ROMAN_SEASONS[it] }
    Regex("""\b0*(\d{1,2})(?:st|nd|rd|th)\s*season\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    Regex("""\bseason\s*[-:=]?\s*0*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    Regex("""\bseason\s*[-:=]?\s*(viii|vii|vi|iv|ix|iii|ii|x|v|i)\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (roman(it.groupValues[1]) != null) return roman(it.groupValues[1]) }
    return null
}

/**
 * Extracts the season number a source entry *is* from its title / query text.
 * AniList splits later seasons into separate entries ("… - Season 4"); TMDB
 * titles usually don't, so the search query is checked too.
 * Matches: "Season 4", "Season IV", "S4", "Part 2", "4th Season", "Season-4".
 * Returns null when no explicit season is present (caller defaults to 1 / all seasons).
 */
fun parseSeasonNumberFromText(text: String?): Int? {
    if (text.isNullOrBlank()) return null
    fun num(s: String?): Int? = s?.toIntOrNull()?.takeIf { it in 1..50 }
    fun roman(s: String?): Int? = s?.lowercase()?.let { ROMAN_SEASONS[it] }
    // "4th Season" / "2nd Season"
    Regex("""\b0*(\d{1,2})(?:st|nd|rd|th)\s*season\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    // "Season 4", "Season-4", "Season: 4"
    Regex("""\bseason\s*[-:=]?\s*0*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    // "Season IV"
    Regex("""\bseason\s*[-:=]?\s*(viii|vii|vi|iv|ix|iii|ii|x|v|i)\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (roman(it.groupValues[1]) != null) return roman(it.groupValues[1]) }
    // "Part 2" / "Cour 2" (split-cour continuation treated as next season)
    Regex("""\b(?:part|cour)\s*[-:=]?\s*0*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    // "2nd Cour"
    Regex("""\b0*(\d{1,2})(?:st|nd|rd|th)\s*cour\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    // "S4" / " S04 " (standalone code, not inside a word)
    Regex("""(?:^|[\s\-:])S0*(\d{1,2})(?=$|[\s\-:.])""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    return null
}

/** Runaway guard for chart paging: 6 pages x 50 = up to 300 titles. */
internal const val CHART_MAX_PAGES = 6

/**
 * Progressive Seasonal Chart / This Season load state, published after
 * each AniList page so the grid can show page 1 while later pages are
 * still in flight instead of a bare spinner for the whole lineup.
 * [totalCount] is AniList's `pageInfo.total` for the (adult-filtered)
 * season, capped at what paging can actually deliver
 * ([CHART_MAX_PAGES] x perPage); null when AniList did not report one.
 * [hasMore] is false on the final page.
 */
data class SeasonalChartProgress(
    val loadedCount: Int,
    val totalCount: Int?,
    val page: Int,
    val hasMore: Boolean,
)

/**
 * Outcome of paging a seasonal lineup. [complete] is false when a
 * later page failed and [results] is only the pages fetched before
 * the failure: such a lineup must be shown as partial (with a retry)
 * and must never be cached as a fresh complete lineup — doing so hid
 * the missing titles for the whole 6 h Discover TTL (hunt7 B1).
 * [totalCount] is AniList's season total capped at what paging can
 * deliver, and never below the loaded count; null when unreported.
 */
data class SeasonalChartOutcome(
    val results: List<MetadataResult>,
    val complete: Boolean,
    val totalCount: Int?,
)

/**
 * Pages a seasonal lineup, publishing the deduped partial lineup after
 * every page via [onProgress]. A later page failing keeps the pages
 * already fetched (most of the season beats an error grid) but marks
 * the outcome incomplete; page 1 failing still throws, and
 * cancellation always propagates instead of masquerading as a partial
 * success. Reaching the [maxPages] cap counts as complete: the total
 * is capped at what paging can deliver, so the count stays honest.
 * [fetchPage] returns (results, hasNextPage, total). Pure apart from
 * [fetchPage], so paging/progress rules are unit-testable without the
 * network.
 */
internal suspend fun collectSeasonalChartPages(
    maxPages: Int,
    perPage: Int,
    fetchPage: suspend (Int) -> Triple<List<MetadataResult>, Boolean, Int?>,
    onProgress: (List<MetadataResult>, SeasonalChartProgress) -> Unit = { _, _ -> },
): SeasonalChartOutcome {
    val pages = mutableListOf<List<MetadataResult>>()
    val cap = maxPages.coerceAtLeast(1) * perPage.coerceAtLeast(1)
    var page = 1
    var totalCount: Int? = null
    var complete = true
    while (page <= maxPages.coerceAtLeast(1)) {
        val fetched = try {
            fetchPage(page)
        } catch (e: CancellationException) {
            throw e
        } catch (error: Exception) {
            if (page == 1) throw error
            complete = false
            break
        }
        val (results, hasNext, total) = fetched
        pages += results
        // Hunt10 L1: cap the lineup itself — an over-delivering page
        // made "showing X of Y" exceed the stated cap. An empty page
        // (all rows mapped to null) with hasNextPage is not complete:
        // keep paging within the cap instead of caching a truncated
        // lineup as fresh.
        val partial = mergeChartPages(pages).take(cap)
        totalCount = total?.takeIf { it > 0 }?.coerceAtMost(cap)
            ?.coerceAtLeast(partial.size) ?: totalCount
        val hasMore = hasNext && page < maxPages.coerceAtLeast(1) &&
            partial.size < cap
        if (hasNext && !hasMore && page >= maxPages.coerceAtLeast(1)) {
            // Cap reached with more pages beyond it: complete at cap.
        } else if (hasNext && results.isEmpty() && page >= maxPages.coerceAtLeast(1)) {
            complete = false
        }
        onProgress(
            partial,
            SeasonalChartProgress(
                loadedCount = partial.size,
                totalCount = totalCount,
                page = page,
                hasMore = hasMore,
            ),
        )
        if (!hasMore) break
        page++
    }
    val results = mergeChartPages(pages).take(cap)
    return SeasonalChartOutcome(
        results = results,
        complete = complete,
        totalCount = totalCount?.coerceIn(results.size, cap),
    )
}

data class MetadataResult(
    val source: String,
    val sourceId: String,
    val title: String,
    val posterUrl: String,
    val description: String,
    val tags: List<String>,
    /** AniList community tags (rank-filtered, adult ones never included). */
    val communityTags: List<String> = emptyList(),
    val seasonEpisodeCounts: List<Int>,
    val streamCandidates: List<StreamCandidate>,
    val year: String = "",
    val type: MediaType = MediaType.Series,
    /** Season number per entry in [seasonEpisodeCounts] (parallel list). Empty = [1]. */
    val seasonNumbers: List<Int> = emptyList(),
    /** Source format string (AniList `format`: TV, OVA, MOVIE...); null when unknown. */
    val format: String? = null,
    /** Epoch millis of the first air time when the source exposes it. */
    val releaseAt: Long? = null,
    /** Precision of the source's release date (exact/month-year/TBA). */
    val releasePrecision: SchedulePrecision = SchedulePrecision.Exact,
    /** Release year when the source knows only a month or a year. */
    val releaseYear: Int? = null,
    /** Release month 1..12 when the source knows a month but no day. */
    val releaseMonth: Int? = null,
    /** Nothing has aired yet (exactly `!airingStarted` for AniList/TVmaze). */
    val upcoming: Boolean = false,
    /** Alternate titles; not shown in the UI, persisted on the item for file matching. */
    val altTitles: List<String> = emptyList(),
    /** Source says the show is still airing. */
    val airing: Boolean = false,
    /** Source reports at least one episode aired. */
    val airingStarted: Boolean = false,
    /** Next episode number when the source knows it. */
    val nextEpisode: Int? = null,
    /** Season that the next episode belongs to. */
    val nextEpisodeSeason: Int? = null,
    /** Epoch millis of the next airing episode. */
    val nextAirAt: Long? = null,
    /** Per-episode duration in minutes when the source exposes it (AniList `duration`). */
    val episodeDurationMin: Int = 0,
    /** AniList popularity (users with the title on a list); 0 = unknown. */
    val popularity: Int = 0,
    /** AniList average score 0-100; 0 = unknown/unrated. */
    val averageScore: Int = 0,
) {
    /** The source's release schedule at its real precision. */
    fun releaseSchedule(): ReleaseSchedule = when (releasePrecision) {
        SchedulePrecision.MonthYear -> ReleaseSchedule.monthYear(releaseYear, releaseMonth)
        SchedulePrecision.Tba -> ReleaseSchedule.tba(releaseYear)
        SchedulePrecision.Exact -> ReleaseSchedule.exact(releaseAt)
    }
}

/** AniList GraphQL `Page` envelope for search/Discover/fetchAiring. All fields nullable with defaults to mirror the old `opt*` tolerance. */
@Serializable
internal data class AniListGraphQlErrorDto(val message: String? = null)

/**
 * Hunt10 M10: a 200 GraphQL response can carry `errors` with null or
 * partial data. Decoding that as an empty success cached "nothing to
 * discover" for the whole TTL; it is a failure instead.
 */
internal fun throwIfGraphQlErrors(errors: List<AniListGraphQlErrorDto>) {
    if (errors.isNotEmpty()) {
        throw IllegalStateException(
            "AniList GraphQL error: " +
                errors.mapNotNull { it.message }.joinToString("; ").take(300)
        )
    }
}

@Serializable
internal data class AniListPageResponseDto(
    val data: AniListDataDto? = null,
    @Serializable(with = LenientListSerializer::class)
    val errors: List<AniListGraphQlErrorDto> = emptyList(),
)

@Serializable
internal data class AniListDataDto(val Page: AniListPageDto? = null)

@Serializable
internal data class AniListMediaResponseDto(
    val data: AniListMediaDataDto? = null,
    @Serializable(with = LenientListSerializer::class)
    val errors: List<AniListGraphQlErrorDto> = emptyList(),
)

@Serializable
internal data class AniListMediaDataDto(val Media: AniListMediaDto? = null)

@Serializable
internal data class AniListPageDto(
    @Serializable(with = LenientListSerializer::class)
    val media: List<AniListMediaDto> = emptyList(),
    val pageInfo: AniListChartPageInfoDto? = null
)

@Serializable
internal data class AniListChartPageInfoDto(
    val hasNextPage: Boolean? = null,
    @Serializable(with = LenientIntSerializer::class)
    val total: Int? = null,
)

@Serializable
internal data class AniListMediaDto(
    @Serializable(with = LenientLongSerializer::class)
    val id: Long? = null,
    val title: AniListTitleDto? = null,
    @Serializable(with = LenientListSerializer::class)
    val synonyms: List<String> = emptyList(),
    val coverImage: AniListCoverDto? = null,
    val description: String? = null,
    @Serializable(with = LenientListSerializer::class)
    val genres: List<String> = emptyList(),
    @Serializable(with = LenientListSerializer::class)
    val tags: List<AniListTagDto> = emptyList(),
    @Serializable(with = LenientIntSerializer::class)
    val episodes: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val duration: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val popularity: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val averageScore: Int? = null,
    val format: String? = null,
    val status: String? = null,
    val startDate: AniListDateDto? = null,
    val nextAiringEpisode: AniListNextAiringDto? = null,
    @Serializable(with = LenientListSerializer::class)
    val externalLinks: List<AniListExternalLinkDto> = emptyList(),
)

@Serializable
internal data class AniListTitleDto(
    val english: String? = null,
    val romaji: String? = null,
    val native: String? = null,
)

@Serializable
internal data class AniListTagDto(
    val name: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val rank: Int? = null,
    val isAdult: Boolean? = null,
)

@Serializable
internal data class AniListCoverDto(val large: String? = null, val extraLarge: String? = null)

@Serializable
internal data class AniListDateDto(
    @Serializable(with = LenientIntSerializer::class)
    val year: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val month: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val day: Int? = null,
)

@Serializable
internal data class AniListNextAiringDto(
    @Serializable(with = LenientIntSerializer::class)
    val episode: Int? = null,
    @Serializable(with = LenientLongSerializer::class)
    val airingAt: Long? = null,
)

@Serializable
internal data class AniListExternalLinkDto(
    val site: String? = null,
    val url: String? = null,
    val type: String? = null,
)

@Serializable
internal data class AniListSearchVariables(val search: String)

@Serializable
internal data class AniListQueryOnlyDto(val query: String)

/**
 * AniList publishes each season as a separate entry, so search must return
 * every match instead of the single `Media(search:)` hit.
 */
internal fun parseAniListPage(json: String, query: String): List<MetadataResult> =
    parseAniListPageWithInfo(json, query).first

/** Page results plus AniList's hasNextPage flag (false when absent). */
internal fun parseAniListPageWithInfo(
    json: String,
    query: String,
): Pair<List<MetadataResult>, Boolean> {
    val (results, hasNext, _) = parseAniListPageWithTotal(json, query)
    return results to hasNext
}

/** Page results, hasNextPage, and AniList's total for the query (null when absent). */
internal fun parseAniListPageWithTotal(
    json: String,
    query: String,
): Triple<List<MetadataResult>, Boolean, Int?> {
    val decoded = decodeNetworkJson<AniListPageResponseDto>(json)
    throwIfGraphQlErrors(decoded.errors)
    val page = decoded.data?.Page
    val media = page?.media.orEmpty()
    return Triple(
        media.mapNotNull { mapAniListMedia(it, query) },
        page?.pageInfo?.hasNextPage == true,
        page?.pageInfo?.total?.takeIf { it > 0 },
    )
}

internal fun mapAniListMedia(media: AniListMediaDto, query: String): MetadataResult? {
    // Hunt10 L3: negative/zero AniList ids are not identities.
    val id = media.id?.takeIf { it > 0 }?.toString() ?: return null
    val english = media.title?.english.stringOrEmpty()
    val romaji = media.title?.romaji.stringOrEmpty()
    val native = media.title?.native.stringOrEmpty()
    val title = english.ifBlank { romaji.ifBlank { native } }
    if (title.isBlank()) return null
    val altTitles = mutableListOf<String>()
    listOf(english, romaji, native).forEach { addAltTitle(altTitles, it) }
    media.synonyms.forEach { addAltTitle(altTitles, it) }
    val poster = media.coverImage?.large.orEmpty()
    val desc = stripHtml(media.description.orEmpty())
    val tags = media.genres
    // Community tags, adult ones excluded silently, kept only when AniList
    // ranks them as strongly relevant to this title.
    val communityTags = media.tags.asSequence()
        .filter { it.isAdult != true && (it.rank ?: 0) >= MIN_COMMUNITY_TAG_RANK }
        .sortedByDescending { it.rank ?: 0 }
        .mapNotNull { it.name?.trim()?.takeIf { name -> name.isNotEmpty() } }
        .distinct()
        .toList()
    val totalFromSource = media.episodes?.takeIf { it in 1..100_000 }
    val nextEpisodeRaw = media.nextAiringEpisode?.episode?.takeIf { it > 0 }
    // Hunt9 #18: the next-episode number is NOT a season total.
    // Storing it as exact made isFinale always true for long-runners
    // and the progress denominator wrong. Unknown stays unknown
    // (empty counts); the form's own default applies only if the
    // user adds it without a total.
    val inferredTotal = totalFromSource
    val isMovie = media.format.equals("MOVIE", ignoreCase = true)
    val mediaType = if (isMovie) MediaType.Movie else MediaType.Series
    // AniList models each season as its own entry ("…Season 4"). Its `season`
    // field is the release season (WINTER/SPRING…), not the sequel number,
    // so the number comes from the entry's title (then the search query).
    val detectedSeason = if (isMovie) null
        else detectSeasonNumber(title, media.synonyms, query)
    val seasons = when {
        isMovie -> listOf(1)
        inferredTotal != null -> listOf(inferredTotal)
        else -> emptyList()
    }
    val seasonNumbers = when {
        isMovie -> listOf(1)
        seasons.isNotEmpty() -> listOf(detectedSeason ?: 1)
        else -> emptyList()
    }
    val streams = mutableListOf<StreamCandidate>()
    for (link in media.externalLinks) {
        val site = link.site.orEmpty()
        val url = link.url.orEmpty()
        // AniList ExternalLinkType: INFO | STREAMING | SOCIAL.
        // Only STREAMING links are playback candidates — INFO (wiki/official sites)
        // or SOCIAL links must not become the item's streamUrl via applyFetch.
        if (!link.type.equals("STREAMING", ignoreCase = true)) continue
        // Hunt10 L3: only http(s) stream candidates may be opened.
        if (url.startsWith("https://") || url.startsWith("http://")) {
            streams.add(StreamCandidate(site.ifBlank { "Official" }, url))
        }
    }
    val year = media.startDate?.year?.takeIf { it > 0 }?.toString() ?: ""
    val startAt = startDateMillis(media.startDate)
    val startSchedule = ReleaseSchedule.fromDateParts(
        media.startDate?.year, media.startDate?.month, media.startDate?.day
    )
    val info = airingFromAniList(
        status = media.status.orEmpty(),
        nextEpisode = nextEpisodeRaw,
        nextAiringAtMillis = media.nextAiringEpisode?.airingAt?.takeIf { it > 0 }?.times(1000L),
        startAtMillis = startAt,
        nextEpisodeSeason = detectedSeason,
    )
    return MetadataResult(
        source = "AniList",
        sourceId = id,
        title = title,
        posterUrl = poster,
        description = desc,
        tags = tags,
        seasonEpisodeCounts = seasons,
        streamCandidates = streams,
        year = year,
        type = mediaType,
        communityTags = communityTags,
        seasonNumbers = seasonNumbers,
        format = media.format,
        releaseAt = if (info.airingStarted) null else info.nextAirAt ?: startAt,
        // A known next-episode airtime is exact; otherwise the
        // startDate precision stands (month-year / TBA-with-year),
        // never padded into a fake exact day.
        releasePrecision = when {
            info.airingStarted -> SchedulePrecision.Exact
            info.nextAirAt != null -> SchedulePrecision.Exact
            else -> startSchedule.precision
        },
        releaseYear = if (info.airingStarted || info.nextAirAt != null) {
            null
        } else {
            startSchedule.year
        },
        releaseMonth = if (info.airingStarted || info.nextAirAt != null) {
            null
        } else {
            startSchedule.month
        },
        upcoming = !info.airingStarted,
        altTitles = altTitles,
        airing = info.airing,
        airingStarted = info.airingStarted,
        nextEpisode = info.nextEpisode,
        nextEpisodeSeason = info.nextEpisodeSeason ?: 1,
        nextAirAt = info.nextAirAt,
        episodeDurationMin = media.duration?.coerceIn(0, 24 * 60) ?: 0,
        popularity = media.popularity?.coerceAtLeast(0) ?: 0,
        averageScore = media.averageScore?.coerceIn(0, 100) ?: 0,
    )
}

/** DTO twin of the old `JSONObject.stringOrEmpty(key)`: null/missing and the literal string "null" become "", everything else is trimmed. */
private fun String?.stringOrEmpty(): String =
    this?.trim()?.takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()

/**
 * AniList status → airing facts:
 * - `RELEASING`: still airing; episode N is the next one (`airingStarted` when N > 1).
 * - `NOT_YET_RELEASED`: has not aired; use the advertised airtime or season start.
 * - Anything else: has aired (finished / cancelled / hiatus); no projecting forward.
 */
internal data class TvmazeSchedule(
    val seasonEpisodeCounts: List<Pair<Int, Int>>,
    val airedCount: Int,
    val nextEpisode: Int?,
    val nextEpisodeSeason: Int?,
    val nextAirAt: Long?,
    /** Latest aired numbered episode (airstamp <= now), reconstructed from the full list. */
    val lastAiredEpisode: Int? = null,
    val lastAiredEpisodeSeason: Int? = null,
    val lastAiredAt: Long? = null,
)

/**
 * TVMaze show IDs are positive integers. Anything else (path traversal,
 * query smuggling, blanks) can only come from imported data and must never
 * be interpolated into a request URL.
 */
internal fun validTvmazeShowId(showId: String): String? {
    val trimmed = showId.trim()
    if (trimmed.isEmpty() || !trimmed.all { it.isDigit() }) return null
    return trimmed.takeIf { (it.toLongOrNull() ?: 0L) > 0L }
}

@Serializable
internal data class TvmazeEpisodeDto(
    @Serializable(with = LenientIntSerializer::class)
    val season: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val number: Int? = null,
    val airstamp: String? = null,
)

@Serializable
internal data class TvmazeImageDto(
    val original: String? = null,
    val medium: String? = null,
)

@Serializable
internal data class TvmazeShowDto(
    @Serializable(with = LenientIntSerializer::class)
    val id: Int? = null,
    val name: String? = null,
    val image: TvmazeImageDto? = null,
    val summary: String? = null,
    @Serializable(with = LenientListSerializer::class)
    val genres: List<String> = emptyList(),
    val status: String? = null,
    val premiered: String? = null,
)

/** One `/search/shows` hit: normally `{show: {...}}`, but the show fields are duplicated at top level so a bare show object also decodes (mirrors the old `entry.optJSONObject("show") ?: entry` fallback). */
@Serializable
internal data class TvmazeSearchEntryDto(
    val show: TvmazeShowDto? = null,
    @Serializable(with = LenientIntSerializer::class)
    val id: Int? = null,
    val name: String? = null,
    val image: TvmazeImageDto? = null,
    val summary: String? = null,
    @Serializable(with = LenientListSerializer::class)
    val genres: List<String> = emptyList(),
    val status: String? = null,
    val premiered: String? = null,
) {
    fun asShow(): TvmazeShowDto =
        show ?: TvmazeShowDto(id, name, image, summary, genres, status, premiered)
}

/**
 * Pure schedule parsing of a TVMaze `GET /shows/{id}/episodes` payload.
 * - Episodes with `season <= 0` (specials) do not count toward season counts.
 * - An episode is **aired** when its `airstamp` parses and is `<= now`;
 *   `nextAirAt` is the smallest future airtime, with its season/number.
 * - `lastAired*` is the latest aired numbered episode, so consumers (e.g.
 *   catch-up) can see an episode that aired even after `nextAirAt` advances.
 */
internal fun parseTvmazeSchedule(episodes: List<TvmazeEpisodeDto>, now: Long): TvmazeSchedule {
    val bySeason = mutableMapOf<Int, Int>()
    var nextAirAt: Long? = null
    var nextEpisode: Int? = null
    var nextSeason: Int? = null
    var airedCount = 0
    var lastAiredAt: Long? = null
    var lastAiredEpisode: Int? = null
    var lastAiredSeason: Int? = null
    for (ep in episodes) {
        val season = ep.season ?: 0
        // Hunt9 #18: specials (season 0) never count toward aired /
        // next-episode math and can never become nextEpisodeSeason=0.
        if (season <= 0) continue
        bySeason[season] = (bySeason[season] ?: 0) + 1
        val air = parseAirstampMillis(ep.airstamp.orEmpty())
        if (air == null) continue
        val number = ep.number ?: 0
        if (air <= now) {
            airedCount++
            // Same-timestamp episodes: highest episode wins, not
            // list order.
            if (number > 0 && (lastAiredAt == null || air > lastAiredAt!! ||
                    (air == lastAiredAt && number > (lastAiredEpisode ?: 0)))
            ) {
                lastAiredAt = air
                lastAiredEpisode = number
                lastAiredSeason = season
            }
        } else if (nextAirAt == null || air < nextAirAt!! ||
            (air == nextAirAt && number > 0 && number < (nextEpisode ?: Int.MAX_VALUE))
        ) {
            nextAirAt = air
            nextEpisode = number.takeIf { it > 0 }
            nextSeason = season
        }
    }
    return TvmazeSchedule(
        seasonEpisodeCounts = bySeason.toList().sortedBy { it.first },
        airedCount = airedCount,
        nextEpisode = nextEpisode,
        nextEpisodeSeason = nextSeason,
        nextAirAt = nextAirAt,
        lastAiredEpisode = lastAiredEpisode,
        lastAiredEpisodeSeason = lastAiredSeason,
        lastAiredAt = lastAiredAt,
    )
}

/**
 * TVmaze status → airing facts. A running show with aired episodes is
 * **Ongoing** (previous bug: it was tagged "Coming Soon"). A running show
 * with nothing aired yet is **upcoming**.
 */
internal fun tvmazeAiring(status: String, schedule: TvmazeSchedule): AiringInfo {
    val hasNext = schedule.nextAirAt != null
    val running = status.equals("Running", ignoreCase = true)
    return AiringInfo(
        airing = running,
        airingStarted = schedule.airedCount > 0,
        nextEpisode = if (running && hasNext) schedule.nextEpisode else null,
        nextEpisodeSeason = if (running && hasNext) schedule.nextEpisodeSeason else null,
        nextAirAt = if (running && hasNext) schedule.nextAirAt else null,
        lastAiredEpisode = schedule.lastAiredEpisode,
        lastAiredEpisodeSeason = schedule.lastAiredEpisodeSeason,
        lastAiredAt = schedule.lastAiredAt,
    )
}

internal fun airingFromAniList(
    status: String,
    nextEpisode: Int?,
    nextAiringAtMillis: Long?,
    startAtMillis: Long?,
    nextEpisodeSeason: Int? = null,
): AiringInfo = when {
    status.equals("RELEASING", ignoreCase = true) -> AiringInfo(
        airing = true,
        // Unknown next episode on a RELEASING show means hiatus/no
        // schedule data, not "not started" — unless the start date is
        // still in the future. nextEpisode == 1 is the only clear
        // not-started signal.
        airingStarted = when {
            // Ep 1 whose airtime already passed has started (hunt9 #18).
            nextEpisode == 1 && nextAiringAtMillis != null ->
                nextAiringAtMillis <= System.currentTimeMillis()
            nextEpisode != null -> nextEpisode > 1
            startAtMillis != null -> startAtMillis <= System.currentTimeMillis()
            else -> true
        },
        nextEpisode = nextEpisode,
        nextEpisodeSeason = nextEpisodeSeason,
        nextAirAt = nextAiringAtMillis,
    )
    status.equals("NOT_YET_RELEASED", ignoreCase = true) -> AiringInfo(
        airing = false,
        airingStarted = false,
        nextEpisode = nextEpisode,
        nextEpisodeSeason = nextEpisodeSeason,
        nextAirAt = nextAiringAtMillis ?: startAtMillis,
    )
    // Hunt9 #18: HIATUS means it started; CANCELLED only counts as
    // started when something actually aired (next ep > 1 or a past
    // start); unknown statuses claim nothing.
    status.equals("HIATUS", ignoreCase = true) ->
        AiringInfo(airing = false, airingStarted = true, nextEpisodeSeason = nextEpisodeSeason)
    status.equals("FINISHED", ignoreCase = true) ->
        AiringInfo(airing = false, airingStarted = true, nextEpisodeSeason = nextEpisodeSeason)
    status.equals("CANCELLED", ignoreCase = true) -> AiringInfo(
        airing = false,
        airingStarted = (nextEpisode ?: 0) > 1 ||
            (startAtMillis != null && startAtMillis <= System.currentTimeMillis()),
        nextEpisodeSeason = nextEpisodeSeason,
    )
    else -> AiringInfo(
        airing = false,
        airingStarted = (nextEpisode ?: 0) > 1 ||
            (startAtMillis != null && startAtMillis <= System.currentTimeMillis()),
        nextEpisodeSeason = nextEpisodeSeason,
    )
}

private fun addAltTitle(target: MutableList<String>, raw: String?) {
    val value = raw?.trim().orEmpty()
    if (value.isBlank()) return
    if (target.any { it.equals(value, ignoreCase = true) }) return
    target.add(value)
}

/** TVMaze airstamp is ISO-8601 with offset, e.g. 2027-01-17T15:00:00+00:00. */
private fun parseAirstampMillis(text: String): Long? {
    return runCatching {
        java.time.OffsetDateTime.parse(text.trim()).toInstant().toEpochMilli()
    }.getOrNull()
}

private fun startDateMillis(date: AniListDateDto?): Long? {
    if (date == null) return null
    val year = date.year ?: 0
    val month = date.month ?: 0
    val day = date.day ?: 0
    if (year <= 0 || month !in 1..12 || day !in 1..31) return null
    return runCatching {
        java.time.LocalDate.of(year, month, day)
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }.getOrNull()
}

private fun stripHtml(html: String): String {
    if (html.isBlank()) return ""
    return html
        .replace(Regex("<[^>]*>"), "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .trim()
}

@Serializable
internal data class TmdbSearchDto(
    @Serializable(with = LenientListSerializer::class)
    val results: List<TmdbItemDto> = emptyList()
)

@Serializable
internal data class TmdbItemDto(
    @Serializable(with = LenientIntSerializer::class)
    val id: Int? = null,
    val title: String? = null,
    val original_title: String? = null,
    val name: String? = null,
    val original_name: String? = null,
    val poster_path: String? = null,
    val overview: String? = null,
    val release_date: String? = null,
    val first_air_date: String? = null,
)

@Serializable
internal data class TmdbSeasonsDto(
    @Serializable(with = LenientListSerializer::class)
    val seasons: List<TmdbSeasonDto> = emptyList()
)

@Serializable
internal data class TmdbSeasonDto(
    @Serializable(with = LenientIntSerializer::class)
    val season_number: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val episode_count: Int? = null,
)

@Serializable
internal data class TmdbImagesDto(
    @Serializable(with = LenientListSerializer::class)
    val posters: List<TmdbPosterDto> = emptyList()
)

@Serializable
internal data class TmdbPosterDto(
    val file_path: String? = null,
    val iso_639_1: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val vote_count: Int? = null,
    val vote_average: Double? = null,
)

/**
 * Picks the TMDB poster for [language] (issue #439): highest-voted poster
 * tagged with that language, else a textless (`iso_639_1 == null`) poster,
 * else null so the caller keeps the primary/search poster. [Original]
 * never overrides.
 */
internal fun selectTmdbPosterPath(posters: List<TmdbPosterDto>, language: PosterLanguage): String? {
    val code = language.tmdbCode ?: return null
    val usable = posters.filter { !it.file_path.isNullOrBlank() }
    fun best(candidates: List<TmdbPosterDto>): String? = candidates
        .maxWithOrNull(compareBy({ it.vote_count ?: 0 }, { it.vote_average ?: 0.0 }))
        ?.file_path
    return best(usable.filter { it.iso_639_1.equals(code, ignoreCase = true) })
        ?: best(usable.filter { it.iso_639_1.isNullOrBlank() })
}

@Serializable
internal data class TmdbProvidersDto(val results: Map<String, TmdbRegionDto> = emptyMap())

@Serializable
internal data class TmdbRegionDto(
    @Serializable(with = LenientListSerializer::class)
    val flatrate: List<TmdbProviderDto> = emptyList()
)

@Serializable
internal data class TmdbProviderDto(
    val provider_name: String? = null,
    val link: String? = null,
)

@Serializable
internal data class OmdbSearchDto(
    val Response: String? = null,
    val Error: String? = null,
    @Serializable(with = LenientListSerializer::class)
    val Search: List<OmdbSearchItemDto> = emptyList(),
)

@Serializable
internal data class OmdbSearchItemDto(
    val imdbID: String? = null,
    val Title: String? = null,
    val Year: String? = null,
    val Poster: String? = null,
    val Type: String? = null,
)

@Serializable
internal data class OmdbDetailDto(
    val Response: String? = null,
    val Title: String? = null,
    val Year: String? = null,
    val Poster: String? = null,
    val Type: String? = null,
    val Plot: String? = null,
    val Genre: String? = null,
    val Released: String? = null,
    val totalSeasons: String? = null,
)

@Serializable
internal data class OmdbSeasonDto(
    val Response: String? = null,
    val Episodes: List<JsonElement> = emptyList(),
)

/**
 * One metadata search's full outcome (hunt9 #7): results plus which
 * sources failed, so "no results" (every source answered, none
 * matched) is distinguishable from "search failed" (offline, 429,
 * bad key) and a partial failure no longer silently hides a source.
 */
data class SearchOutcome(
    val results: List<MetadataResult>,
    val failedSources: List<String> = emptyList(),
    /** Sources that answered 429, with the server's retry delay. */
    val rateLimitedSources: List<String> = emptyList(),
    val retryAfterMs: Long? = null,
) {
    val allFailed: Boolean get() = results.isEmpty() && failedSources.isNotEmpty()
}

/** HTTP failure carrying status + server-requested retry delay (hunt10 M9). */
internal class MetadataHttpException(
    val code: Int,
    val retryAfterMs: Long?,
    message: String,
) : IllegalStateException(message)

/** Retry-After (seconds or HTTP-date) / AniList X-RateLimit-Reset. */
internal fun parseRetryAfterMs(
    retryAfter: String?,
    rateLimitReset: String?,
    now: Long,
): Long? {
    retryAfter?.trim()?.toLongOrNull()?.let { seconds ->
        return (seconds.coerceIn(0, 86_400) * 1000L)
    }
    retryAfter?.trim()?.takeIf { it.isNotEmpty() }?.let { date ->
        runCatching {
            java.time.ZonedDateTime.parse(
                date, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            ).toInstant().toEpochMilli() - now
        }.getOrNull()?.let { return it.coerceIn(0, 86_400_000L) }
    }
    rateLimitReset?.trim()?.toLongOrNull()?.let { epochSeconds ->
        return (epochSeconds * 1000L - now).coerceIn(0, 86_400_000L)
    }
    return null
}

/** Named-source search: failures are reported, never swallowed. */
internal suspend fun runNamedSearchSources(
    sources: List<Pair<String, suspend () -> List<MetadataResult>>>,
    onPartial: ((results: List<MetadataResult>, pendingSources: List<String>) -> Unit)? = null,
): SearchOutcome = coroutineScope {
    val slots = arrayOfNulls<List<MetadataResult>>(sources.size)
    val failures = arrayOfNulls<Exception>(sources.size)
    val lock = Any()
    sources.mapIndexed { index, (_, source) ->
        async {
            try {
                val outcome = source()
                synchronized(lock) {
                    slots[index] = outcome
                    onPartial?.invoke(
                        slots.filterNotNull().flatten(),
                        sources.indices.filter { slots[it] == null && failures[it] == null }
                            .map { sources[it].first },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Hunt10 L4: a disconnect-IOException from cancellation
                // must not masquerade as a source failure/result.
                currentCoroutineContext().ensureActive()
                synchronized(lock) {
                    failures[index] = e
                    onPartial?.invoke(
                        slots.filterNotNull().flatten(),
                        sources.indices.filter { slots[it] == null && failures[it] == null }
                            .map { sources[it].first },
                    )
                }
            }
        }
    }.awaitAll()
    val failed = sources.indices.filter { failures[it] != null }.map { sources[it].first }
    val rateLimited = sources.indices
        .filter { (failures[it] as? MetadataHttpException)?.code == 429 }
        .map { sources[it].first }
    SearchOutcome(
        results = slots.filterNotNull().flatten(),
        failedSources = failed,
        rateLimitedSources = rateLimited,
        retryAfterMs = failures.filterIsInstance<MetadataHttpException>()
            .mapNotNull { it.retryAfterMs }.maxOrNull(),
    )
}

/**
 * Runs every search source concurrently and concatenates the results in
 * source-priority order, regardless of which source answers first.
 * A failing source contributes nothing instead of failing the whole search
 * (the old sequential behaviour); cancellation still propagates.
 */
internal suspend fun runSearchSources(
    sources: List<suspend () -> List<MetadataResult>>,
): List<MetadataResult> = coroutineScope {
    sources.map { source ->
        async {
            try {
                source()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }.awaitAll().flatten()
}

/**
 * Streaming variant of [runSearchSources]: [onPartial] fires as each
 * named source settles (success or failure) with the results so far —
 * always concatenated in source-priority order, so a fast low-priority
 * source is shown immediately and a slower high-priority source is
 * inserted ahead of it when it lands — plus the names still pending.
 * The first result no longer waits for the slowest source. A failing
 * source contributes nothing and leaves the pending list; cancellation
 * still propagates. Snapshots are published in settling order (never
 * backwards). [onPartial] runs on the completing source's dispatcher,
 * so callers publishing UI state must tolerate that (Compose
 * snapshot state does), and it must not block.
 */
internal suspend fun runSearchSourcesStreaming(
    sources: List<Pair<String, suspend () -> List<MetadataResult>>>,
    onPartial: (results: List<MetadataResult>, pendingSources: List<String>) -> Unit,
): List<MetadataResult> = coroutineScope {
    val slots = arrayOfNulls<List<MetadataResult>>(sources.size)
    val lock = Any()
    sources.mapIndexed { index, (_, source) ->
        async {
            val outcome = try {
                source()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            // Publish inside the lock (hunt7 B7): building the
            // snapshot under the lock but calling onPartial outside
            // it let an older snapshot land after a newer one,
            // flickering the UI backwards and resurrecting pending
            // sources. The callback only publishes UI state, so
            // holding the lock across it cannot deadlock a source.
            synchronized(lock) {
                slots[index] = outcome
                val merged = slots.filterNotNull().flatten()
                val pending = sources.indices
                    .filter { slots[it] == null }
                    .map { sources[it].first }
                onPartial(merged, pending)
            }
            outcome
        }
    }.awaitAll().flatten()
}

/**
 * Order-preserving parallel map with at most [limit] blocks in flight, so
 * per-hit detail fetches overlap without bursting a source's rate limit.
 */
internal suspend fun <T, R> List<T>.mapBoundedParallel(
    limit: Int,
    block: suspend (T) -> R,
): List<R> = coroutineScope {
    val gate = Semaphore(limit)
    map { item -> async { gate.withPermit { ensureActive(); block(item) } } }.awaitAll()
}

/**
 * Poster for a TVMaze show: `medium` (~210px wide) is plenty for grid/detail
 * cards and far cheaper to download/decode/cache than `original`, which can
 * be several megapixels. Falls back to `original` only when no medium exists.
 */
/** Validated TMDB poster CDN URL; a hostile poster_path cannot escape the host. */
internal fun tmdbPosterPathUrl(path: String?): String {
    val raw = path?.trim().orEmpty()
    if (!raw.matches(Regex("^/[A-Za-z0-9._/-]+$")) || ".." in raw) return ""
    return "https://image.tmdb.org/t/p/w500$raw"
}

internal fun tvmazePosterUrl(image: TvmazeImageDto?): String =
    image?.medium?.takeIf { it.isNotBlank() } ?: image?.original.orEmpty()

/**
 * Region TMDB queries (watch providers) run for: the device's region, read
 * at call time so a system region change is picked up by the next search
 * without a restart. When the locale carries no ISO 3166-1 country code the
 * English (TMDB default) market is used, so the fallback is `US`.
 */
internal fun systemRegion(locale: Locale = Locale.getDefault()): String =
    locale.country.takeIf { it.length == 2 }?.uppercase(Locale.ROOT)
        ?: Locale.ENGLISH.country.takeIf { it.length == 2 }
        ?: "US"

class MetadataRepository {

    private val searchCache =
        LinkedHashMap<String, Pair<Long, SearchOutcome>>(16, 0.75f, true)

    private companion object {
        const val SEARCH_CACHE_TTL_MS = 5 * 60_000L
    }

    /**
     * One AniList `Page` request for an already-collected `id_in` list:
     * `{id -> AiringInfo}`. Non-numeric ids are skipped before the call.
     */
    suspend fun fetchAiring(sourceIds: List<String>): Map<String, AiringInfo> = withContext(Dispatchers.IO) {
        if (sourceIds.isEmpty()) return@withContext emptyMap()
        val ids = sourceIds.mapNotNull { it.trim().toIntOrNull() }.distinct()
        if (ids.isEmpty()) return@withContext emptyMap()
        // The id list is interpolated as a GraphQL literal; declaring an
        // `($ids: [Int])` variable here made AniList reject the request with
        // "Variable $ids is never used" (400), silently breaking refresh.
        val body = NetworkJson.instance.encodeToString(
            AniListQueryOnlyDto.serializer(),
            AniListQueryOnlyDto("""
                query {
                  Page(page: 1, perPage: 50) {
                    media(id_in: $ids, type: ANIME) {
                      id status
                      nextAiringEpisode { episode airingAt }
                    }
                  }
                }
            """.trimIndent()),
        )
        val decoded = postJson<AniListPageResponseDto>("https://graphql.anilist.co", body)
        throwIfGraphQlErrors(decoded.errors)
        val media = decoded.data?.Page?.media.orEmpty()
        val out = LinkedHashMap<String, AiringInfo>()
        for (m in media) {
            val id = m.id?.takeIf { it > 0 }?.toString() ?: continue
            out[id] = airingFromAniList(
                status = m.status.orEmpty(),
                nextEpisode = m.nextAiringEpisode?.episode?.takeIf { it > 0 },
                nextAiringAtMillis = m.nextAiringEpisode?.airingAt?.takeIf { it > 0 }?.times(1000L),
                startAtMillis = null,
            )
        }
        out
    }

    /**
     * TVMaze status + episode schedule for one show, via
     * `GET /shows/{id}` and `GET /shows/{id}/episodes`. Null on failure so the
     * refresher retries next open instead of clearing stored values.
     */
    suspend fun fetchTvmazeAiring(showId: String): AiringInfo? = withContext(Dispatchers.IO) {
        // sourceId can arrive via imported data; only a plain positive
        // numeric ID may be interpolated into the URL path.
        val safeShowId = validTvmazeShowId(showId) ?: return@withContext null
        try {
            val show = getJson<TvmazeShowDto>("https://api.tvmaze.com/shows/$safeShowId")
            val schedule = parseTvmazeSchedule(
                decodeNetworkJsonList<TvmazeEpisodeDto>(getJsonText("https://api.tvmaze.com/shows/$safeShowId/episodes")),
                System.currentTimeMillis(),
            )
            tvmazeAiring(show.status.orEmpty(), schedule)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Release schedule for one linked title, at the precision its
     * source actually knows (exact / month-year / TBA). AniList reads
     * `startDate` parts, TMDB the detail date string, TVMaze the
     * premiere/next-episode airtime, OMDb `Released`. MyDramaList has
     * no fetch API in Seriee (import-only), so it — like an unlinked
     * title or a missing TMDB/OMDb key — answers [ScheduleFetch
     * .NoSource] instead of guessing.
     */
    suspend fun fetchReleaseSchedule(
        item: MediaItem,
        tmdbKey: String? = null,
        omdbKey: String? = null,
    ): ScheduleFetch = withContext(Dispatchers.IO) {
        val id = item.sourceId.trim()
        if (id.isBlank()) return@withContext ScheduleFetch.NoSource
        try {
            when {
                item.source.equals("AniList", ignoreCase = true) -> {
                    val numericId = id.toIntOrNull()?.takeIf { it > 0 }
                        ?: return@withContext ScheduleFetch.NoSource
                    val body = NetworkJson.instance.encodeToString(
                        AniListQueryOnlyDto.serializer(),
                        AniListQueryOnlyDto(
                            "query { Media(id: $numericId, type: ANIME) { " +
                                "status startDate { year month day } " +
                                "nextAiringEpisode { episode airingAt } } }"
                        ),
                    )
                    val decoded = decodeNetworkJson<AniListMediaResponseDto>(
                        postJsonText("https://graphql.anilist.co", body)
                    )
                    throwIfGraphQlErrors(decoded.errors)
                    val media = decoded.data?.Media
                        ?: return@withContext ScheduleFetch.Failed
                    val next = media.nextAiringEpisode
                    // A next-episode airtime is the premiere only when
                    // nothing has aired yet; later episodes must not
                    // pose as the release date.
                    val premiereAt = next?.airingAt?.takeIf { it > 0 }?.times(1000L)
                        ?.takeIf {
                            media.status.equals("NOT_YET_RELEASED", ignoreCase = true) ||
                                (next.episode ?: 0) <= 1
                        }
                    ScheduleFetch.Found(
                        ReleaseSchedule.fromDateParts(
                            media.startDate?.year,
                            media.startDate?.month,
                            media.startDate?.day,
                            exactMillis = premiereAt,
                        ),
                        "AniList",
                    )
                }
                item.source.equals("TMDB", ignoreCase = true) -> {
                    val key = tmdbKey?.trim().orEmpty()
                    if (key.isBlank() || id.toLongOrNull() == null) {
                        return@withContext ScheduleFetch.NoSource
                    }
                    val typePath = if (item.type == MediaType.Movie) "movie" else "tv"
                    val detail = getJson<TmdbItemDto>(
                        "https://api.themoviedb.org/3/$typePath/${URLEncoder.encode(id, "UTF-8")}" +
                            "?api_key=${URLEncoder.encode(key, "UTF-8")}"
                    )
                    ScheduleFetch.Found(
                        ReleaseSchedule.fromIsoDate(
                            detail.release_date ?: detail.first_air_date
                        ),
                        "TMDB",
                    )
                }
                item.source.equals("TVMaze", ignoreCase = true) -> {
                    val safeId = validTvmazeShowId(id)
                        ?: return@withContext ScheduleFetch.NoSource
                    val show = getJson<TvmazeShowDto>("https://api.tvmaze.com/shows/$safeId")
                    val schedule = parseTvmazeSchedule(
                        decodeNetworkJsonList<TvmazeEpisodeDto>(
                            getJsonText("https://api.tvmaze.com/shows/$safeId/episodes")
                        ),
                        System.currentTimeMillis(),
                    )
                    val info = tvmazeAiring(show.status.orEmpty(), schedule)
                    val premiereAt = info.nextAirAt?.takeIf { !info.airingStarted }
                    ScheduleFetch.Found(
                        ReleaseSchedule.fromIsoDate(show.premiered).let { premiered ->
                            if (premiereAt != null) {
                                ReleaseSchedule.exact(premiereAt)
                            } else {
                                premiered
                            }
                        },
                        "TVMaze",
                    )
                }
                item.source.equals("OMDb", ignoreCase = true) -> {
                    val key = omdbKey?.trim().orEmpty()
                    if (key.isBlank()) return@withContext ScheduleFetch.NoSource
                    val detail = getJson<OmdbDetailDto>(
                        "https://www.omdbapi.com/?apikey=${URLEncoder.encode(key, "UTF-8")}" +
                            "&i=${URLEncoder.encode(id, "UTF-8")}"
                    )
                    if (!detail.Response.equals("True", ignoreCase = true)) {
                        return@withContext ScheduleFetch.Failed
                    }
                    val exact = parseOmdbDateMillis(detail.Released)
                    ScheduleFetch.Found(
                        if (exact != null) {
                            ReleaseSchedule.exact(exact)
                        } else {
                            ReleaseSchedule.tba(
                                detail.Year?.take(4)?.toIntOrNull()
                            )
                        },
                        "OMDb",
                    )
                }
                else -> ScheduleFetch.NoSource
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ScheduleFetch.Failed
        }
    }

    suspend fun search(
        query: String,
        tmdbKey: String? = null,
        omdbKey: String? = null,
        region: String = systemRegion(),
        posterLanguage: PosterLanguage = PosterLanguage.Original,
        onPartial: ((results: List<MetadataResult>, pendingSources: List<String>) -> Unit)? = null
    ): Result<List<MetadataResult>> {
        val outcome = searchWithOutcome(query, tmdbKey, omdbKey, region, posterLanguage, onPartial)
        return when {
            outcome.results.isNotEmpty() -> Result.success(outcome.results)
            // Genuine no-match: every source answered. Success with an
            // empty list, not a fake "check your connection" failure.
            outcome.failedSources.isEmpty() -> Result.success(emptyList())
            else -> Result.failure(
                IllegalStateException(
                    "Search failed: ${outcome.failedSources.joinToString()}"
                )
            )
        }
    }

    suspend fun searchWithOutcome(
        query: String,
        tmdbKey: String? = null,
        omdbKey: String? = null,
        region: String = systemRegion(),
        posterLanguage: PosterLanguage = PosterLanguage.Original,
        onPartial: ((results: List<MetadataResult>, pendingSources: List<String>) -> Unit)? = null
    ): SearchOutcome =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@withContext SearchOutcome(emptyList())
            // Hunt9 #26 / hunt10 M9: short-lived result cache so
            // repeat queries do not re-burn OMDb/TMDB quota. Keyed by
            // query + which credentialed sources are configured (key
            // hashes only, never the keys themselves).
            val cacheKey = listOf(
                trimmed.lowercase(), region, posterLanguage.name,
                tmdbKey?.trim()?.hashCode()?.toString() ?: "-",
                omdbKey?.trim()?.hashCode()?.toString() ?: "-",
            ).joinToString("|")
            synchronized(searchCache) {
                val hit = searchCache[cacheKey]
                if (hit != null &&
                    System.currentTimeMillis() - hit.first < SEARCH_CACHE_TTL_MS
                ) {
                    onPartial?.invoke(hit.second.results, emptyList())
                    return@withContext hit.second
                }
            }
            // All sources run concurrently (each has a 15 s timeout, so the
            // old sequential chain could take the sum of all four on a bad
            // network); results keep source-priority order: AniList, then
            // TVMaze (free, no key, precise next-episode airtimes), then
            // TMDB, then OMDb last so the others win ties.
            val sources = mutableListOf<Pair<String, suspend () -> List<MetadataResult>>>(
                "AniList" to { searchAniList(trimmed) },
                "TVMaze" to { searchTVMaze(trimmed) },
            )
            if (!tmdbKey.isNullOrBlank()) {
                val key = tmdbKey.trim()
                sources += "TMDB" to { searchTmdb(trimmed, key, region, posterLanguage) }
            }
            if (!omdbKey.isNullOrBlank()) {
                val key = omdbKey.trim()
                sources += "OMDb" to { searchOmdb(trimmed, key) }
            }
            val outcome = runNamedSearchSources(sources, onPartial)
            // Cache only complete answers; a partial failure must
            // retry the missing source next time.
            if (outcome.failedSources.isEmpty()) {
                synchronized(searchCache) {
                    searchCache[cacheKey] =
                        System.currentTimeMillis() to outcome
                    while (searchCache.size > 20) {
                        searchCache.remove(searchCache.keys.first())
                    }
                }
            }
            outcome
        }

    /** F5 (Discover): currently trending anime on AniList. */
    suspend fun discoverTrending(): Result<List<MetadataResult>> = withContext(Dispatchers.IO) {
        // isAdult false: Discover never fetches adult titles, so counts,
        // badges and tag options only ever see the filtered set.
        // Cancellation must stay cancellation (hunt8 C11), like
        // seasonalChart: runCatching turned it into a failure Result
        // and the holder stamped backoff for a cancelled load.
        try {
            Result.success(anilistPage("""sort: TRENDING_DESC, isAdult: false"""))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * F5 (Discover): anime of the current season on AniList, by popularity.
     * The full lineup (up to [CHART_MAX_PAGES] pages), not just the top 20,
     * so This Season covers everything the chart does.
     */
    suspend fun discoverSeasonal(
        onProgress: (List<MetadataResult>, SeasonalChartProgress) -> Unit = { _, _ -> },
    ): Result<SeasonalChartOutcome> =
        seasonalChart(SeasonalSelection.current(), onProgress = onProgress)

    /**
     * Seasonal chart (issue #425): one AniList season by popularity.
     * Pages through the whole lineup (#516: the old single top-50 page
     * meant sort/Type/Tag filters only ever saw 50 titles, and a
     * movie/tag outside them could never appear), capped at
     * [CHART_MAX_PAGES] pages as a runaway guard. Season/year are
     * enum/int values from our own picker, never raw user text, so
     * interpolating them into the query is safe.
     */
    suspend fun seasonalChart(
        selection: SeasonalSelection,
        perPage: Int = 50,
        maxPages: Int = CHART_MAX_PAGES,
        onProgress: (List<MetadataResult>, SeasonalChartProgress) -> Unit = { _, _ -> },
    ): Result<SeasonalChartOutcome> =
        withContext(Dispatchers.IO) {
            // runCatching would swallow cancellation into a failure
            // Result; a cancelled load must stay cancelled (hunt7 B1).
            try {
                Result.success(collectSeasonalChartPages(
                    maxPages = maxPages,
                    perPage = perPage,
                    fetchPage = { page ->
                        // Pace sequential chart pages (hunt10 M9).
                        if (page > 1) kotlinx.coroutines.delay(350)
                        anilistPageWithTotal(
                            """season: ${selection.season.name}, seasonYear: ${selection.year}, sort: POPULARITY_DESC, isAdult: false""",
                            perPage = perPage,
                            page = page,
                        )
                    },
                    onProgress = onProgress,
                ))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private suspend fun anilistPage(args: String, perPage: Int = 20): List<MetadataResult> =
        anilistPageResult(args, perPage = perPage, page = 1).first

    private suspend fun anilistPageResult(
        args: String,
        perPage: Int = 20,
        page: Int = 1,
    ): Pair<List<MetadataResult>, Boolean> {
        val (results, hasNext, _) = anilistPageWithTotal(args, perPage, page)
        return results to hasNext
    }

    private suspend fun anilistPageWithTotal(
        args: String,
        perPage: Int = 20,
        page: Int = 1,
    ): Triple<List<MetadataResult>, Boolean, Int?> {
        val body = NetworkJson.instance.encodeToString(
            AniListQueryOnlyDto.serializer(),
            AniListQueryOnlyDto("""
                query {
                  Page(page: $page, perPage: $perPage) {
                    pageInfo { hasNextPage total }
                    media(type: ANIME, $args) {
                      id title { english romaji native } synonyms
                      coverImage { large } description genres episodes duration format status popularity averageScore
                      tags { name rank isAdult }
                      startDate { year month day }
                      nextAiringEpisode { airingAt episode }
                      externalLinks { url site type }
                    }
                  }
                }
            """.trimIndent()),
        )
        return parseAniListPageWithTotal(postJsonText("https://graphql.anilist.co", body), "")
    }

    private suspend fun searchAniList(query: String): List<MetadataResult> {
        val body = encodeGraphQlRequest("""
                query (${'$'}search: String) {
                  Page(page: 1, perPage: 10) {
                    media(search: ${'$'}search, type: ANIME, sort: SEARCH_MATCH, isAdult: false) {
                      id title { english romaji native } synonyms
                      coverImage { large } description genres episodes duration format status popularity averageScore
                      tags { name rank isAdult }
                      startDate { year month day }
                      nextAiringEpisode { airingAt episode }
                      externalLinks { url site type }
                    }
                  }
                }
            """.trimIndent(), AniListSearchVariables(query))
        return parseAniListPage(postJsonText("https://graphql.anilist.co", body), query)
    }

    private fun parseIsoDateMillis(text: String?): Long? {
        val raw = text?.trim().orEmpty()
        if (raw.length < 10) return null
        return runCatching {
            java.time.LocalDate.parse(raw.substring(0, 10))
                .atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    /**
     * TVMaze search (free, no key): GET /search/shows?q=...
     * For each hit we fetch /shows/{id}/episodes once to derive
     * (a) real season/episode counts and (b) the next future airstamp —
     * the countdown source for Coming Soon when AniList/TMDB dates are coarse.
     */
    private suspend fun searchTVMaze(query: String): List<MetadataResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val entries = decodeNetworkJsonList<TvmazeSearchEntryDto>(getJsonText("https://api.tvmaze.com/search/shows?q=$encoded"))
        // Hunt10 L3: filter invalid ids/titles BEFORE the top-3 cut.
        val valid = entries.map { it.asShow() }.filter { show ->
            (show.id ?: 0) > 0 && !show.name.isNullOrBlank()
        }
        // The per-hit episode fetches overlap (bounded, order preserved).
        return valid.take(3).mapBoundedParallel(3) { show ->
            val id = show.id.toString()
            val title = show.name.orEmpty()
            val poster = tvmazePosterUrl(show.image)
            val description = stripHtml(show.summary.orEmpty())
            val tags = show.genres.map { it.trim() }.filter { it.isNotEmpty() }
            val status = show.status.orEmpty()
            val premiered = show.premiered.orEmpty()
            val year = premiered.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) } ?: ""

            // Episodes give season structure and the schedule (next future episode).
            val schedule = fetchTvmazeEpisodes(id)
            val info = tvmazeAiring(status, schedule)
            val seasonCounts = schedule.seasonEpisodeCounts
            val seasonEpisodeCounts = if (seasonCounts.isEmpty()) listOf(1) else seasonCounts.map { it.second }
            val seasonNumbers = if (seasonCounts.isEmpty()) listOf(1) else seasonCounts.map { it.first }
            // Hunt10 L3: unaired + no schedule is still upcoming
            // when the premiere is future / in development.
            val premiereSchedule = ReleaseSchedule.fromIsoDate(show.premiered)
            val upcoming = !info.airingStarted &&
                (info.nextAirAt != null ||
                    ReleaseSchedules.isUpcoming(
                        premiereSchedule, System.currentTimeMillis()
                    ) ||
                    status.equals("In Development", ignoreCase = true) ||
                    status.equals("To Be Determined", ignoreCase = true))

            MetadataResult(
                source = "TVMaze",
                sourceId = id,
                title = title,
                posterUrl = poster,
                description = description,
                tags = tags,
                seasonEpisodeCounts = seasonEpisodeCounts,
                streamCandidates = emptyList(),
                year = year,
                type = MediaType.Series,
                seasonNumbers = seasonNumbers,
                releaseAt = if (upcoming) {
                    info.nextAirAt ?: premiereSchedule.releaseDate
                } else null,
                releasePrecision = if (info.nextAirAt != null) {
                    SchedulePrecision.Exact
                } else premiereSchedule.precision,
                releaseYear = premiereSchedule.year,
                releaseMonth = premiereSchedule.month,
                upcoming = upcoming,
                airing = info.airing,
                airingStarted = info.airingStarted,
                nextEpisode = info.nextEpisode,
                nextEpisodeSeason = info.nextEpisodeSeason,
                nextAirAt = info.nextAirAt,
            )
        }.filterNotNull()
    }

    private suspend fun fetchTvmazeEpisodes(showId: String): TvmazeSchedule {
        val safeShowId = validTvmazeShowId(showId)
            ?: return TvmazeSchedule(emptyList(), 0, null, null, null)
        return parseTvmazeSchedule(
            decodeNetworkJsonList<TvmazeEpisodeDto>(getJsonText("https://api.tvmaze.com/shows/$safeShowId/episodes")),
            System.currentTimeMillis(),
        )
    }

    private suspend fun searchTmdb(query: String, key: String, region: String, posterLanguage: PosterLanguage = PosterLanguage.Original): List<MetadataResult> =
        // Hunt9 #18: supervisor so one side failing cannot cancel
        // the other; both failing still throws (source failure).
        kotlinx.coroutines.supervisorScope {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val encodedKey = URLEncoder.encode(key, "UTF-8")
            // Movie and TV searches (and each hit's detail calls) overlap;
            // results keep the old movie-then-TV order.
            val movies = async {
                val movieJson = getJson<TmdbSearchDto>("https://api.themoviedb.org/3/search/movie?api_key=$encodedKey&query=$encoded&include_adult=false")
                movieJson.results.filter { (it.id ?: 0) > 0 && (it.title.orEmpty().ifBlank { it.original_title.orEmpty() }).isNotBlank() }.take(5).mapBoundedParallel(5) { item ->
                    val id = item.id?.toString().orEmpty()
                    val title = item.title.orEmpty().ifBlank { item.original_title.orEmpty() }
                    val posterPath = item.poster_path.orEmpty()
                    val poster = tmdbPosterUrl(key, "movie", id, posterLanguage)
                        ?: tmdbPosterPathUrl(posterPath)
                    // TMDB search does not include genre names, only ids — skip tags.
                    val releaseSchedule = ReleaseSchedule.fromIsoDate(item.release_date)
                    val releaseAt = releaseSchedule.releaseDate
                    val altTitles = mutableListOf<String>()
                    addAltTitle(altTitles, item.original_title)
                    MetadataResult(
                        source = "TMDB",
                        sourceId = id,
                        title = title,
                        posterUrl = poster,
                        description = item.overview.orEmpty(),
                        tags = emptyList(),
                        seasonEpisodeCounts = listOf(1),
                        streamCandidates = fetchTmdbProviders(key, "movie", id, region),
                        year = item.release_date.orEmpty().take(4),
                        type = MediaType.Movie,
                        seasonNumbers = listOf(1),
                        releaseAt = releaseAt,
                        releasePrecision = releaseSchedule.precision,
                        releaseYear = releaseSchedule.year,
                        releaseMonth = releaseSchedule.month,
                        upcoming = ReleaseSchedules.isUpcoming(
                            releaseSchedule, System.currentTimeMillis()
                        ),
                        altTitles = altTitles
                    )
                }
            }
            val tv = async {
                val tvJson = getJson<TmdbSearchDto>("https://api.themoviedb.org/3/search/tv?api_key=$encodedKey&query=$encoded&include_adult=false")
                tvJson.results.filter { (it.id ?: 0) > 0 && (it.name.orEmpty().ifBlank { it.original_name.orEmpty() }).isNotBlank() }.take(5).mapBoundedParallel(5) { item ->
                    val id = item.id?.toString().orEmpty()
                    val title = item.name.orEmpty().ifBlank { item.original_name.orEmpty() }
                    val posterPath = item.poster_path.orEmpty()
                    val poster = tmdbPosterUrl(key, "tv", id, posterLanguage)
                        ?: tmdbPosterPathUrl(posterPath)
                    val firstAir = item.first_air_date.orEmpty()
                    val releaseSchedule = ReleaseSchedule.fromIsoDate(firstAir)
                    val releaseAt = releaseSchedule.releaseDate
                    // Episode count requires a detail call — keep (season_number, episode_count).
                    val allSeasons = fetchTmdbSeasons(key, id)
                    // TMDB returns the whole show; if the query/title names one season
                    // ("re:zero season 4") expose only that season so Pick Folder lands on it.
                    // Title only: the query must not label a result.
                    val wantedSeason = parseSeasonNumberFromText(title)
                    val pickedSeasons = if (wantedSeason != null && allSeasons.any { it.first == wantedSeason }) {
                        allSeasons.filter { it.first == wantedSeason }
                    } else allSeasons
                    val altTitles = mutableListOf<String>()
                    addAltTitle(altTitles, item.original_name)
                    MetadataResult(
                        source = "TMDB",
                        sourceId = id,
                        title = title,
                        posterUrl = poster,
                        description = item.overview.orEmpty(),
                        tags = emptyList(),
                        seasonEpisodeCounts = pickedSeasons.map { it.second },
                        streamCandidates = fetchTmdbProviders(key, "tv", id, region),
                        year = firstAir.take(4),
                        type = MediaType.Series,
                        seasonNumbers = pickedSeasons.map { it.first },
                        releaseAt = releaseAt,
                        releasePrecision = releaseSchedule.precision,
                        releaseYear = releaseSchedule.year,
                        releaseMonth = releaseSchedule.month,
                        upcoming = ReleaseSchedules.isUpcoming(
                            releaseSchedule, System.currentTimeMillis()
                        ),
                        altTitles = altTitles
                    )
                }
            }
            val movieOutcome = runCatching { movies.await() }
            val tvOutcome = runCatching { tv.await() }
            if (movieOutcome.isFailure && tvOutcome.isFailure) {
                throw movieOutcome.exceptionOrNull()
                    ?: IllegalStateException("TMDB search failed")
            }
            movieOutcome.getOrDefault(emptyList()) +
                tvOutcome.getOrDefault(emptyList())
        }

    /**
     * OMDb search (optional key, free 1000/day): GET ?s=query then a detail
     * call (?i=imdbID&plot=short) per hit to fill plot/genres.
     * Season counts are only prefilled for single-season series; multi-season
     * counts are left empty so the user edits totals (OMDb has no season
     * list endpoint — counting each season would need one call per season).
     */
    private suspend fun searchOmdb(query: String, key: String): List<MetadataResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val encodedKey = URLEncoder.encode(key, "UTF-8")
        val searchJson = getJson<OmdbSearchDto>("https://www.omdbapi.com/?apikey=$encodedKey&s=$encoded")
        if (!searchJson.Response.equals("True", ignoreCase = true)) {
            // "Movie not found" is a genuine no-match; an invalid key
            // or quota error is a source failure (hunt9 #7).
            val error = searchJson.Error.orEmpty()
            if (error.isNotBlank() &&
                !error.contains("not found", ignoreCase = true)
            ) throw IllegalStateException("OMDb: $error")
            return emptyList()
        }
        // Per-hit detail calls overlap (bounded, order preserved).
        return searchJson.Search.take(5).mapBoundedParallel(5) { item ->
            val imdbId = item.imdbID.orEmpty().trim()
            if (imdbId.isBlank()) return@mapBoundedParallel null
            val detail = try {
                getJson<OmdbDetailDto>("https://www.omdbapi.com/?apikey=$encodedKey&i=${URLEncoder.encode(imdbId, "UTF-8")}&plot=short")
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                ?: return@mapBoundedParallel null
            if (!detail.Response.equals("True", ignoreCase = true)) return@mapBoundedParallel null

            val title = detail.Title.orEmpty().ifBlank { item.Title.orEmpty() }
            if (title.isBlank()) return@mapBoundedParallel null
            val typeStr = detail.Type.orEmpty().ifBlank { item.Type.orEmpty() }
            // Hunt10 L3: games/episodes are not series.
            if (!typeStr.equals("movie", ignoreCase = true) &&
                !typeStr.equals("series", ignoreCase = true)
            ) return@mapBoundedParallel null
            val mediaType = if (typeStr.equals("movie", ignoreCase = true)) MediaType.Movie else MediaType.Series
            val yearRaw = detail.Year.orEmpty().ifBlank { item.Year.orEmpty() }
            val year = yearRaw.take(4).takeIf { it.all(Char::isDigit) } ?: ""
            val posterRaw = detail.Poster.orEmpty().ifBlank { item.Poster.orEmpty() }
            val poster = if (posterRaw.equals("N/A", ignoreCase = true)) "" else posterRaw
            val description = detail.Plot?.takeUnless { it.equals("N/A", ignoreCase = true) }.orEmpty()
            val genreRaw = detail.Genre.orEmpty()
            val tags = if (genreRaw.equals("N/A", ignoreCase = true)) emptyList()
                else genreRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() && !it.equals("N/A", ignoreCase = true) }
            val releaseAt = parseOmdbDateMillis(detail.Released)
            val upcoming = releaseAt != null && releaseAt > System.currentTimeMillis()

            val (counts, numbers) = when {
                mediaType == MediaType.Movie -> Pair(listOf(1), listOf(1))
                else -> {
                    val totalSeasons = detail.totalSeasons.orEmpty().toIntOrNull()
                        ?.takeIf { it in 1..200 }
                    if (totalSeasons == 1) {
                        val count = fetchOmdbSeasonEpisodeCount(encodedKey, imdbId, 1)
                        // Hunt9 #18: a failed count is unknown, not a
                        // fabricated 1-episode season.
                        if (count != null) Pair(listOf(count), listOf(1))
                        else Pair(emptyList(), emptyList())
                    } else Pair(emptyList(), emptyList())
                }
            }

            MetadataResult(
                source = "OMDb",
                sourceId = imdbId,
                title = title,
                posterUrl = poster,
                description = description,
                tags = tags,
                seasonEpisodeCounts = counts,
                streamCandidates = emptyList(),
                year = year,
                type = mediaType,
                seasonNumbers = numbers,
                releaseAt = releaseAt,
                upcoming = upcoming
            )
        }.filterNotNull()
    }

    /** Episode count of one season via ?i=&Season=n (Episodes array length), or null. */
    private suspend fun fetchOmdbSeasonEpisodeCount(encodedKey: String, imdbId: String, season: Int): Int? {
        // Cancellation propagates; other failures are "unknown".
        return try {
            val json = getJson<OmdbSeasonDto>("https://www.omdbapi.com/?apikey=$encodedKey&i=${URLEncoder.encode(imdbId, "UTF-8")}&Season=$season")
            if (!json.Response.equals("True", ignoreCase = true)) return null
            json.Episodes.size.takeIf { it > 0 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** OMDb Released looks like "24 Sep 2008" (English names, arbitrary day padding). */
    private fun parseOmdbDateMillis(text: String?): Long? {
        val raw = text?.trim().orEmpty()
        if (raw.isBlank() || raw.equals("N/A", ignoreCase = true)) return null
        return runCatching {
            java.time.LocalDate.parse(
                raw,
                java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
            ).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
    }

    /**
     * Localized TMDB poster via the images endpoint (issue #439), or null
     * when the preference is Original, the key/id is unusable, or TMDB has
     * no poster in that language (caller falls back to the primary poster).
     */
    private suspend fun tmdbPosterUrl(key: String, type: String, id: String, language: PosterLanguage): String? {
        val code = language.tmdbCode ?: return null
        if (id.isBlank() || key.isBlank()) return null
        return try {
            val images = getJson<TmdbImagesDto>(
                "https://api.themoviedb.org/3/$type/${URLEncoder.encode(id, "UTF-8")}/images" +
                    "?api_key=${URLEncoder.encode(key, "UTF-8")}&include_image_language=$code,null"
            )
            selectTmdbPosterPath(images.posters, language)
                ?.let { tmdbPosterPathUrl(it).takeIf { url -> url.isNotEmpty() } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Primary (default-language) TMDB poster via the detail endpoint:
     * the fallback when [tmdbPosterUrl] has no localized variant (or the
     * preference is Original), mirroring search's poster_path fallback.
     */
    private suspend fun tmdbPrimaryPosterUrl(key: String, type: String, id: String): String? =
        try {
            val detail = getJson<TmdbItemDto>(
                "https://api.themoviedb.org/3/$type/${URLEncoder.encode(id, "UTF-8")}" +
                    "?api_key=${URLEncoder.encode(key, "UTF-8")}"
            )
            detail.poster_path?.takeIf { it.isNotBlank() }
                ?.let { tmdbPosterPathUrl(it).takeIf { url -> url.isNotEmpty() } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /**
     * Refetches one title's poster from its source in [language]
     * (issue #439). Returns null when the source has no usable variant —
     * the caller keeps the current poster. AniList/TVMaze/OMDb publish a
     * single cover, so they return that cover regardless of language.
     */
    suspend fun fetchPoster(
        source: String,
        sourceId: String,
        type: MediaType,
        language: PosterLanguage,
        tmdbKey: String? = null,
        omdbKey: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        val id = sourceId.trim()
        if (id.isBlank()) return@withContext null
        try {
            when {
                source.equals("TMDB", ignoreCase = true) -> {
                    val key = tmdbKey?.trim().orEmpty()
                    if (key.isBlank()) null
                    else {
                        val typePath = if (type == MediaType.Movie) "movie" else "tv"
                        tmdbPosterUrl(key, typePath, id, language)
                            ?: tmdbPrimaryPosterUrl(key, typePath, id)
                    }
                }
                source.equals("AniList", ignoreCase = true) -> {
                    val numericId = id.toIntOrNull()?.takeIf { it > 0 } ?: return@withContext null
                    val body = NetworkJson.instance.encodeToString(
                        AniListQueryOnlyDto.serializer(),
                        AniListQueryOnlyDto(
                            "query { Media(id: $numericId, type: ANIME) { coverImage { extraLarge large } } }"
                        ),
                    )
                    val decoded = decodeNetworkJson<AniListMediaResponseDto>(postJsonText("https://graphql.anilist.co", body))
                    throwIfGraphQlErrors(decoded.errors)
                    val media = decoded.data?.Media
                    media?.coverImage?.extraLarge?.takeIf { it.isNotBlank() }
                        ?: media?.coverImage?.large?.takeIf { it.isNotBlank() }
                }
                source.equals("TVMaze", ignoreCase = true) -> {
                    val safeId = validTvmazeShowId(id) ?: return@withContext null
                    val show = getJson<TvmazeShowDto>("https://api.tvmaze.com/shows/$safeId")
                    tvmazePosterUrl(show.image).takeIf { it.isNotBlank() }
                }
                source.equals("OMDb", ignoreCase = true) -> {
                    val key = omdbKey?.trim().orEmpty()
                    if (key.isBlank()) null else {
                        val detail = getJson<OmdbDetailDto>(
                            "https://www.omdbapi.com/?apikey=${URLEncoder.encode(key, "UTF-8")}" +
                                "&i=${URLEncoder.encode(id, "UTF-8")}"
                        )
                        // Hunt10 L3: a Response=False body has no poster.
                        if (!detail.Response.equals("True", ignoreCase = true)) null
                        else detail.Poster?.takeUnless {
                            it.isBlank() || it.equals("N/A", ignoreCase = true)
                        }
                    }
                }
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** (season_number, episode_count) pairs, e.g. (4, 19) for Season 4. */
    private suspend fun fetchTmdbSeasons(key: String, tvId: String): List<Pair<Int, Int>> {
        return try {
            val detail = getJson<TmdbSeasonsDto>("https://api.themoviedb.org/3/tv/${URLEncoder.encode(tvId, "UTF-8")}?api_key=${URLEncoder.encode(key, "UTF-8")}")
            // Hunt10 L3: dedupe season rows, cap absurd counts.
            detail.seasons.mapNotNull { s ->
                val seasonNumber = s.season_number ?: 0
                val epCount = s.episode_count ?: 0
                if (seasonNumber in 1..200 && epCount in 1..100_000) {
                    seasonNumber to epCount
                } else null
            }.groupBy { it.first }
                .map { (season, rows) -> season to rows.maxOf { it.second } }
                .sortedBy { it.first }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchTmdbProviders(key: String, type: String, id: String, region: String): List<StreamCandidate> {
        return try {
            val json = getJson<TmdbProvidersDto>(
                "https://api.themoviedb.org/3/$type/${URLEncoder.encode(id, "UTF-8")}/watch/providers?api_key=${URLEncoder.encode(key, "UTF-8")}&region=${URLEncoder.encode(region, "UTF-8")}"
            )
            val regionObj = json.results[region.uppercase()] ?: json.results[region] ?: return emptyList()
            val out = mutableListOf<StreamCandidate>()
            val fallbackUrl = "https://www.themoviedb.org/$type/$id"
            for (p in regionObj.flatrate) {
                val name = p.provider_name.orEmpty()
                // TMDB flatrate has no direct watch URL; point to TMDB title page where providers are listed.
                val rawLink = p.link.orEmpty()
                val url = if (rawLink.startsWith("https://") ||
                    rawLink.startsWith("http://")
                ) rawLink else fallbackUrl
                if (name.isNotBlank() && url.isNotBlank()) out.add(StreamCandidate(name, url))
            }
            out
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Reads the response body. [HttpURLConnection.getErrorStream] is null
     * when the server sent no error body, so error responses must not
     * dereference it blindly (that NPE masked the real HTTP status).
     * Size-bounded while reading; [decodeNetworkJson] applies the depth cap
     * before the typed parser sees the text.
     */
    /**
     * Runs a blocking HTTP exchange that cancellation actually
     * interrupts (hunt8 C5): cancelling the coroutine disconnects
     * the connection, so a superseded search stops spending data /
     * rate-limit quota instead of running to its 15 s timeout.
     */
    private suspend fun <T> cancellableHttp(
        conn: HttpURLConnection,
        block: () -> T,
    ): T {
        val job = currentCoroutineContext()[Job]
        val handle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) conn.disconnect()
        }
        try {
            currentCoroutineContext().ensureActive()
            val result = block()
            // Hunt10 L4: cancellation disconnects the socket and the
            // blocked read throws IOException, which generic catches
            // turned into empty/null results written after cancel.
            currentCoroutineContext().ensureActive()
            return result
        } finally {
            handle?.dispose()
        }
    }

    private suspend fun getJsonText(urlStr: String): String {
        val cached = HttpConditionalCache.get(urlStr)
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        // TMDB/OMDb URLs carry the API key: never follow a redirect
        // with it (3xx falls into the non-2xx error below; the 304
        // cache path is unaffected). TVMaze keeps following.
        if (isCredentialBearingUrl(urlStr)) conn.disableRedirects()
        conn.requestMethod = "GET"
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "Seriee (Android)")
        // Conditional revalidation for repeat metadata GETs (TVMaze in
        // particular): a 304 reuses the previously bounded body instead
        // of downloading it again. Credentialed URLs are never cached.
        cached?.etag?.let { conn.setRequestProperty("If-None-Match", it) }
        cached?.lastModified?.let { conn.setRequestProperty("If-Modified-Since", it) }
        return cancellableHttp(conn) {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && cached != null) {
                conn.disconnect()
                return@cancellableHttp cached.body
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBoundedText() }.orEmpty()
            val retryAfterMs = parseRetryAfterMs(
                conn.getHeaderField("Retry-After"),
                conn.getHeaderField("X-RateLimit-Reset"),
                System.currentTimeMillis(),
            )
            if (code in 200..299) {
                HttpConditionalCache.put(
                    urlStr,
                    conn.getHeaderField("ETag"),
                    conn.getHeaderField("Last-Modified"),
                    text,
                    conn.getHeaderField("Cache-Control"),
                )
            } else {
                // Hunt10 H3: an error response evicts any stale entry
                // so a later 304 cannot resurrect the old body.
                HttpConditionalCache.evict(urlStr)
            }
            conn.disconnect()
            if (code !in 200..299) {
                throw MetadataHttpException(
                    code, retryAfterMs, "HTTP $code: ${text.take(500)}"
                )
            }
            text
        }
    }

    private suspend inline fun <reified T> getJson(urlStr: String): T =
        decodeNetworkJson(getJsonText(urlStr))

    private suspend fun postJsonText(urlStr: String, body: String): String {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        // AniList GraphQL POST: a 3xx is an error, not a replay target.
        if (isCredentialBearingUrl(urlStr)) conn.disableRedirects()
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "Seriee (Android)")
        return cancellableHttp(conn) {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBoundedText() }.orEmpty()
            val retryAfterMs = parseRetryAfterMs(
                conn.getHeaderField("Retry-After"),
                conn.getHeaderField("X-RateLimit-Reset"),
                System.currentTimeMillis(),
            )
            conn.disconnect()
            if (code !in 200..299) {
                throw MetadataHttpException(
                    code, retryAfterMs, "HTTP $code: ${text.take(500)}"
                )
            }
            text
        }
    }

    private suspend inline fun <reified T> postJson(urlStr: String, body: String): T =
        decodeNetworkJson(postJsonText(urlStr, body))
}
