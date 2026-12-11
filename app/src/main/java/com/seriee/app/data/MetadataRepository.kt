package com.seriee.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

data class StreamCandidate(val name: String, val url: String)

private val ROMAN_SEASONS = mapOf(
    "i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5,
    "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10
)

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
    // "Part 2" (split-cour continuation treated as next season)
    Regex("""\bpart\s*[-:=]?\s*0*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    // "S4" / " S04 " (standalone code, not inside a word)
    Regex("""(?:^|[\s\-:])S0*(\d{1,2})(?=$|[\s\-:.])""", RegexOption.IGNORE_CASE)
        .find(text)?.let { if (num(it.groupValues[1]) != null) return num(it.groupValues[1]) }
    return null
}

data class MetadataResult(
    val source: String,
    val sourceId: String,
    val title: String,
    val posterUrl: String,
    val description: String,
    val tags: List<String>,
    val seasonEpisodeCounts: List<Int>,
    val streamCandidates: List<StreamCandidate>,
    val year: String = "",
    val type: MediaType = MediaType.Series,
    /** Season number per entry in [seasonEpisodeCounts] (parallel list). Empty = [1]. */
    val seasonNumbers: List<Int> = emptyList(),
    /** Epoch millis of the first air time when the source exposes it. */
    val releaseAt: Long? = null,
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
)

/**
 * AniList publishes each season as a separate entry, so search must return
 * every match instead of the single `Media(search:)` hit.
 */
internal fun parseAniListPage(json: JSONObject, query: String): List<MetadataResult> {
    val out = mutableListOf<MetadataResult>()
    val mediaArr = json.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
    if (mediaArr != null) {
        for (i in 0 until mediaArr.length()) {
            val r = mapAniListMedia(mediaArr.optJSONObject(i) ?: continue, query)
            if (r != null) out.add(r)
        }
    }
    return out
}

internal fun mapAniListMedia(media: JSONObject, query: String): MetadataResult? {
    val id = media.stringOrEmpty("id").takeIf { it.isNotEmpty() } ?: return null
    val titleObj = media.optJSONObject("title")
    val english = titleObj?.stringOrEmpty("english").orEmpty()
    val romaji = titleObj?.stringOrEmpty("romaji").orEmpty()
    val native = titleObj?.stringOrEmpty("native").orEmpty()
    val title = english.ifBlank { romaji.ifBlank { native } }
    if (title.isBlank()) return null
    val altTitles = mutableListOf<String>()
    listOf(english, romaji, native).forEach { addAltTitle(altTitles, it) }
    media.optJSONArray("synonyms")?.let { arr ->
        for (i in 0 until arr.length()) addAltTitle(altTitles, arr.optString(i))
    }
    val poster = media.optJSONObject("coverImage")?.optString("large") ?: ""
    val descRaw = media.optString("description")
    val desc = stripHtml(descRaw)
    val tags = mutableListOf<String>()
    val genres = media.optJSONArray("genres")
    if (genres != null) for (i in 0 until genres.length()) tags.add(genres.optString(i))
    val totalFromSource = media.optInt("episodes", 0).takeIf { it > 0 }
    val nextEpisodeRaw = media.optJSONObject("nextAiringEpisode")?.optInt("episode", 0)?.takeIf { it > 0 }
    // Long-running ongoing shows (e.g. ONE PIECE) leave `episodes` null. Their
    // next-airing episode is still a usable lower bound for the season count,
    // so the form gets that number instead of falling back to its 12-episode
    // default.
    val inferredTotal = totalFromSource ?: nextEpisodeRaw?.takeIf { it > 1 }
    val isMovie = media.optString("format").equals("MOVIE", ignoreCase = true)
    val mediaType = if (isMovie) MediaType.Movie else MediaType.Series
    // AniList models each season as its own entry ("…Season 4"). Its `season`
    // field is the release season (WINTER/SPRING…), not the sequel number,
    // so the number comes from the entry's title (then the search query).
    val detectedSeason = if (isMovie) null
        else parseSeasonNumberFromText(title) ?: parseSeasonNumberFromText(query)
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
    val links = media.optJSONArray("externalLinks")
    if (links != null) for (i in 0 until links.length()) {
        val link = links.optJSONObject(i) ?: continue
        val site = link.optString("site")
        val url = link.optString("url")
        // AniList ExternalLinkType: INFO | STREAMING | SOCIAL.
        // Only STREAMING links are playback candidates — INFO (wiki/official sites)
        // or SOCIAL links must not become the item's streamUrl via applyFetch.
        val linkType = link.optString("type")
        if (!linkType.equals("STREAMING", ignoreCase = true)) continue
        if (url.isNotBlank()) streams.add(StreamCandidate(site.ifBlank { "Official" }, url))
    }
    val year = media.optJSONObject("startDate")?.optInt("year", 0)?.takeIf { it > 0 }?.toString() ?: ""
    val startAt = startDateMillis(media.optJSONObject("startDate"))
    val info = airingFromAniList(
        status = media.optString("status"),
        nextEpisode = nextEpisodeRaw,
        nextAiringAtMillis = media.optJSONObject("nextAiringEpisode")?.optLong("airingAt", 0L)?.takeIf { it > 0 }?.times(1000L),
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
        seasonNumbers = seasonNumbers,
        releaseAt = if (info.airingStarted) null else info.nextAirAt ?: startAt,
        upcoming = !info.airingStarted,
        altTitles = altTitles,
        airing = info.airing,
        airingStarted = info.airingStarted,
        nextEpisode = info.nextEpisode,
        nextEpisodeSeason = info.nextEpisodeSeason ?: 1,
        nextAirAt = info.nextAirAt,
        episodeDurationMin = media.optInt("duration", 0).coerceAtLeast(0),
    )
}

private fun JSONObject.stringOrEmpty(key: String): String {
    if (!has(key) || isNull(key)) return ""
    return optString(key).trim().takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
}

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

/**
 * Pure schedule parsing of a TVMaze `GET /shows/{id}/episodes` payload.
 * - Episodes with `season <= 0` (specials) do not count toward season counts.
 * - An episode is **aired** when its `airstamp` parses and is `<= now`;
 *   `nextAirAt` is the smallest future airtime, with its season/number.
 * - `lastAired*` is the latest aired numbered episode, so consumers (e.g.
 *   catch-up) can see an episode that aired even after `nextAirAt` advances.
 */
internal fun parseTvmazeSchedule(episodes: JSONArray, now: Long): TvmazeSchedule {
    val bySeason = mutableMapOf<Int, Int>()
    var nextAirAt: Long? = null
    var nextEpisode: Int? = null
    var nextSeason: Int? = null
    var airedCount = 0
    var lastAiredAt: Long? = null
    var lastAiredEpisode: Int? = null
    var lastAiredSeason: Int? = null
    for (i in 0 until episodes.length()) {
        val ep = episodes.optJSONObject(i) ?: continue
        val season = ep.optInt("season", 0)
        if (season > 0) bySeason[season] = (bySeason[season] ?: 0) + 1
        val air = parseAirstampMillis(ep.optString("airstamp"))
        if (air == null) continue
        if (air <= now) {
            airedCount++
            val number = ep.optInt("number", 0)
            if (season > 0 && number > 0 && (lastAiredAt == null || air >= lastAiredAt!!)) {
                lastAiredAt = air
                lastAiredEpisode = number
                lastAiredSeason = season
            }
        } else if (nextAirAt == null || air < nextAirAt!!) {
            nextAirAt = air
            nextEpisode = ep.optInt("number", 0).takeIf { it > 0 }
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
        airingStarted = (nextEpisode ?: 1) > 1,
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
    else -> AiringInfo(airing = false, airingStarted = true, nextEpisodeSeason = nextEpisodeSeason)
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

private fun startDateMillis(date: JSONObject?): Long? {
    if (date == null) return null
    val year = date.optInt("year", 0)
    val month = date.optInt("month", 0)
    val day = date.optInt("day", 0)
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

class MetadataRepository {

    /**
     * One AniList `Page` request for an already-collected `id_in` list:
     * `{id -> AiringInfo}`. Non-numeric ids are skipped before the call.
     */
    suspend fun fetchAiring(sourceIds: List<String>): Map<String, AiringInfo> = withContext(Dispatchers.IO) {
        if (sourceIds.isEmpty()) return@withContext emptyMap()
        val ids = sourceIds.mapNotNull { it.trim().toIntOrNull() }.distinct()
        if (ids.isEmpty()) return@withContext emptyMap()
        val body = JSONObject().apply {
            put("query", """
                query (${'$'}ids: [Int]) {
                  Page(page: 1, perPage: 50) {
                    media(id_in: $ids, type: ANIME) {
                      id status
                      nextAiringEpisode { episode airingAt }
                    }
                  }
                }
            """.trimIndent())
            put("variables", JSONObject().put("ids", JSONArray(ids)))
        }
        val json = postJson("https://graphql.anilist.co", body)
        val mediaArr = json.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
        if (mediaArr == null) return@withContext emptyMap()
        val out = LinkedHashMap<String, AiringInfo>()
        for (i in 0 until mediaArr.length()) {
            val m = mediaArr.optJSONObject(i) ?: continue
            val id = m.optString("id").trim().takeIf { it.isNotEmpty() } ?: continue
            val nextEp = m.optJSONObject("nextAiringEpisode")
            out[id] = airingFromAniList(
                status = m.optString("status"),
                nextEpisode = nextEp?.optInt("episode", 0)?.takeIf { it > 0 },
                nextAiringAtMillis = nextEp?.optLong("airingAt", 0L)?.takeIf { it > 0 }?.times(1000L),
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
            val show = getJson("https://api.tvmaze.com/shows/$safeShowId")
            val schedule = parseTvmazeSchedule(
                getJsonArray("https://api.tvmaze.com/shows/$safeShowId/episodes"),
                System.currentTimeMillis(),
            )
            tvmazeAiring(show.optString("status"), schedule)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun search(query: String, tmdbKey: String? = null, omdbKey: String? = null, region: String = "ID"): Result<List<MetadataResult>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@withContext Result.failure(IllegalArgumentException("blank query"))
            val results = mutableListOf<MetadataResult>()
            val anilist = runCatching { searchAniList(trimmed) }
            anilist.getOrNull()?.let { results.addAll(it) }
            // TVMaze: free, no key. Best source of precise next-episode airtimes
            // for Western TV, so it sits between AniList and TMDB.
            val tvmaze = runCatching { searchTVMaze(trimmed) }
            tvmaze.getOrNull()?.let { results.addAll(it) }
            if (!tmdbKey.isNullOrBlank()) {
                val tmdb = runCatching { searchTmdb(trimmed, tmdbKey.trim(), region) }
                tmdb.getOrNull()?.let { results.addAll(it) }
            }
            // OMDb: optional key (free 1000/day at omdbapi.com). IMDb-backed
            // movies & series; sits last so AniList/TVMaze/TMDB win ties.
            if (!omdbKey.isNullOrBlank()) {
                val omdb = runCatching { searchOmdb(trimmed, omdbKey.trim()) }
                omdb.getOrNull()?.let { results.addAll(it) }
            }
            if (results.isEmpty()) {
                Result.failure(IllegalStateException("No results"))
            } else Result.success(results)
        }

    /** F5 (Discover): currently trending anime on AniList. */
    suspend fun discoverTrending(): Result<List<MetadataResult>> = withContext(Dispatchers.IO) {
        runCatching { anilistPage("""sort: TRENDING_DESC""") }
    }

    /** F5 (Discover): anime of the current season on AniList, by popularity. */
    suspend fun discoverSeasonal(): Result<List<MetadataResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val now = java.time.LocalDate.now()
            val season = when (now.monthValue) {
                12, 1, 2 -> "WINTER"
                3, 4, 5 -> "SPRING"
                6, 7, 8 -> "SUMMER"
                else -> "FALL"
            }
            val year = if (now.monthValue == 12) now.year + 1 else now.year
            anilistPage("""season: $season, seasonYear: $year, sort: POPULARITY_DESC""")
        }
    }

    private fun anilistPage(args: String): List<MetadataResult> {
        val body = JSONObject().apply {
            put("query", """
                query {
                  Page(page: 1, perPage: 20) {
                    media(type: ANIME, $args) {
                      id title { english romaji native } synonyms
                      coverImage { large } description genres episodes duration format status
                      startDate { year month day }
                      nextAiringEpisode { airingAt episode }
                      externalLinks { url site type }
                    }
                  }
                }
            """.trimIndent())
        }
        return parseAniListPage(postJson("https://graphql.anilist.co", body), "")
    }

    private fun searchAniList(query: String): List<MetadataResult> {
        val body = JSONObject().apply {
            put("query", """
                query (${'$'}search: String) {
                  Page(page: 1, perPage: 10) {
                    media(search: ${'$'}search, type: ANIME, sort: SEARCH_MATCH) {
                      id title { english romaji native } synonyms
                      coverImage { large } description genres episodes duration format status
                      startDate { year month day }
                      nextAiringEpisode { airingAt episode }
                      externalLinks { url site type }
                    }
                  }
                }
            """.trimIndent())
            put("variables", JSONObject().put("search", query))
        }
        return parseAniListPage(postJson("https://graphql.anilist.co", body), query)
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
    private fun searchTVMaze(query: String): List<MetadataResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val array = getJsonArray("https://api.tvmaze.com/search/shows?q=$encoded")
        val list = mutableListOf<MetadataResult>()
        for (i in 0 until minOf(3, array.length())) {
            val entry = array.optJSONObject(i) ?: continue
            val show = entry.optJSONObject("show") ?: entry
            val id = show.optString("id")
            if (id.isBlank()) continue
            val title = show.optString("name")
            if (title.isBlank()) continue
            val image = show.optJSONObject("image")
            val poster = image?.optString("original")
                ?: image?.optString("medium") ?: ""
            val description = stripHtml(show.optString("summary"))
            val tags = mutableListOf<String>()
            val genres = show.optJSONArray("genres")
            if (genres != null) {
                for (g in 0 until genres.length()) {
                    genres.optString(g).trim().takeIf { it.isNotEmpty() }?.let { tags.add(it) }
                }
            }
            val status = show.optString("status")
            val premiered = show.optString("premiered")
            val year = if (premiered.length >= 4) premiered.take(4) else ""

            // Episodes give season structure and the schedule (next future episode).
            val schedule = fetchTvmazeEpisodes(id)
            val info = tvmazeAiring(status, schedule)
            val seasonCounts = schedule.seasonEpisodeCounts
            val seasonEpisodeCounts = if (seasonCounts.isEmpty()) listOf(1) else seasonCounts.map { it.second }
            val seasonNumbers = if (seasonCounts.isEmpty()) listOf(1) else seasonCounts.map { it.first }
            val upcoming = !info.airingStarted && info.nextAirAt != null

            list.add(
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
                    releaseAt = if (upcoming) info.nextAirAt else null,
                    upcoming = upcoming,
                    airing = info.airing,
                    airingStarted = info.airingStarted,
                    nextEpisode = info.nextEpisode,
                    nextEpisodeSeason = info.nextEpisodeSeason,
                    nextAirAt = info.nextAirAt,
                )
            )
        }
        return list
    }

    private fun fetchTvmazeEpisodes(showId: String): TvmazeSchedule {
        val safeShowId = validTvmazeShowId(showId)
            ?: return TvmazeSchedule(emptyList(), 0, null, null, null)
        return parseTvmazeSchedule(
            getJsonArray("https://api.tvmaze.com/shows/$safeShowId/episodes"),
            System.currentTimeMillis(),
        )
    }

    private fun searchTmdb(query: String, key: String, region: String): List<MetadataResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val list = mutableListOf<MetadataResult>()
        // search movie
        val movieJson = getJson("https://api.themoviedb.org/3/search/movie?api_key=${URLEncoder.encode(key, "UTF-8")}&query=$encoded&include_adult=false")
        movieJson.optJSONArray("results")?.let { arr ->
            for (i in 0 until minOf(5, arr.length())) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id")
                val title = item.optString("title") ?: item.optString("original_title") ?: ""
                val posterPath = item.optString("poster_path")
                val poster = if (posterPath.isNotBlank()) "https://image.tmdb.org/t/p/w500$posterPath" else ""
                val desc = item.optString("overview")
                val tags = mutableListOf<String>()
                // TMDB search does not include genre names, only ids — skip.
                val releaseAt = parseIsoDateMillis(item.optString("release_date"))
                val year = (item.optString("release_date").take(4))
                val providers = fetchTmdbProviders(key, "movie", id, region)
                val altTitles = mutableListOf<String>()
                addAltTitle(altTitles, item.optString("original_title"))
                list.add(
                    MetadataResult(
                        source = "TMDB",
                        sourceId = id,
                        title = title,
                        posterUrl = poster,
                        description = desc,
                        tags = tags,
                        seasonEpisodeCounts = listOf(1),
                        streamCandidates = providers,
                        year = year,
                        type = MediaType.Movie,
                        seasonNumbers = listOf(1),
                        releaseAt = releaseAt,
                        upcoming = releaseAt != null && releaseAt > System.currentTimeMillis(),
                        altTitles = altTitles
                    )
                )
            }
        }
        // search tv
        val tvJson = getJson("https://api.themoviedb.org/3/search/tv?api_key=${URLEncoder.encode(key, "UTF-8")}&query=$encoded&include_adult=false")
        tvJson.optJSONArray("results")?.let { arr ->
            for (i in 0 until minOf(5, arr.length())) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id")
                val title = item.optString("name") ?: item.optString("original_name") ?: ""
                val posterPath = item.optString("poster_path")
                val poster = if (posterPath.isNotBlank()) "https://image.tmdb.org/t/p/w500$posterPath" else ""
                val desc = item.optString("overview")
                val firstAir = item.optString("first_air_date")
                val releaseAt = parseIsoDateMillis(firstAir)
                val year = (firstAir.take(4))
                // episode count requires detail call — keep (season_number, episode_count)
                val allSeasons = fetchTmdbSeasons(key, id)
                // TMDB returns the whole show; if the query/title names one season
                // ("re:zero season 4") expose only that season so Pick Folder lands on it.
                val wantedSeason = parseSeasonNumberFromText(title)
                    ?: parseSeasonNumberFromText(query)
                val pickedSeasons = if (wantedSeason != null && allSeasons.any { it.first == wantedSeason }) {
                    allSeasons.filter { it.first == wantedSeason }
                } else allSeasons
                val providers = fetchTmdbProviders(key, "tv", id, region)
                val altTitles = mutableListOf<String>()
                addAltTitle(altTitles, item.optString("original_name"))
                list.add(
                    MetadataResult(
                        source = "TMDB",
                        sourceId = id,
                        title = title,
                        posterUrl = poster,
                        description = desc,
                        tags = emptyList(),
                        seasonEpisodeCounts = pickedSeasons.map { it.second },
                        streamCandidates = providers,
                        year = year,
                        type = MediaType.Series,
                        seasonNumbers = pickedSeasons.map { it.first },
                        releaseAt = releaseAt,
                        upcoming = releaseAt != null && releaseAt > System.currentTimeMillis(),
                        altTitles = altTitles
                    )
                )
            }
        }
        return list
    }

    /**
     * OMDb search (optional key, free 1000/day): GET ?s=query then a detail
     * call (?i=imdbID&plot=short) per hit to fill plot/genres.
     * Season counts are only prefilled for single-season series; multi-season
     * counts are left empty so the user edits totals (OMDb has no season
     * list endpoint — counting each season would need one call per season).
     */
    private fun searchOmdb(query: String, key: String): List<MetadataResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val encodedKey = URLEncoder.encode(key, "UTF-8")
        val searchJson = getJson("https://www.omdbapi.com/?apikey=$encodedKey&s=$encoded")
        if (!searchJson.optString("Response").equals("True", ignoreCase = true)) return emptyList()
        val searchArr = searchJson.optJSONArray("Search") ?: return emptyList()
        val list = mutableListOf<MetadataResult>()
        for (i in 0 until minOf(5, searchArr.length())) {
            val item = searchArr.optJSONObject(i) ?: continue
            val imdbId = item.optString("imdbID").trim()
            if (imdbId.isBlank()) continue
            val detail = runCatching {
                getJson("https://www.omdbapi.com/?apikey=$encodedKey&i=${URLEncoder.encode(imdbId, "UTF-8")}&plot=short")
            }.getOrNull() ?: continue
            if (!detail.optString("Response").equals("True", ignoreCase = true)) continue

            val title = detail.optString("Title").ifBlank { item.optString("Title") }
            if (title.isBlank()) continue
            val typeStr = detail.optString("Type").ifBlank { item.optString("Type") }
            val mediaType = if (typeStr.equals("movie", ignoreCase = true)) MediaType.Movie else MediaType.Series
            val yearRaw = detail.optString("Year").ifBlank { item.optString("Year") }
            val year = yearRaw.take(4).takeIf { it.all(Char::isDigit) } ?: ""
            val posterRaw = detail.optString("Poster").ifBlank { item.optString("Poster") }
            val poster = if (posterRaw.equals("N/A", ignoreCase = true)) "" else posterRaw
            val description = detail.optString("Plot").takeUnless { it.equals("N/A", ignoreCase = true) } ?: ""
            val genreRaw = detail.optString("Genre")
            val tags = if (genreRaw.equals("N/A", ignoreCase = true)) emptyList()
                else genreRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() && !it.equals("N/A", ignoreCase = true) }
            val releaseAt = parseOmdbDateMillis(detail.optString("Released"))
            val upcoming = releaseAt != null && releaseAt > System.currentTimeMillis()

            val (counts, numbers) = when {
                mediaType == MediaType.Movie -> Pair(listOf(1), listOf(1))
                else -> {
                    val totalSeasons = detail.optString("totalSeasons").toIntOrNull()
                    if (totalSeasons == 1) {
                        val count = fetchOmdbSeasonEpisodeCount(encodedKey, imdbId, 1)
                        if (count != null) Pair(listOf(count), listOf(1)) else Pair(listOf(1), listOf(1))
                    } else Pair(emptyList(), emptyList())
                }
            }

            list.add(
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
            )
        }
        return list
    }

    /** Episode count of one season via ?i=&Season=n (Episodes array length), or null. */
    private fun fetchOmdbSeasonEpisodeCount(encodedKey: String, imdbId: String, season: Int): Int? {
        return runCatching {
            val json = getJson("https://www.omdbapi.com/?apikey=$encodedKey&i=${URLEncoder.encode(imdbId, "UTF-8")}&Season=$season")
            if (!json.optString("Response").equals("True", ignoreCase = true)) return@runCatching null
            json.optJSONArray("Episodes")?.length()?.takeIf { it > 0 }
        }.getOrNull()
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

    /** (season_number, episode_count) pairs, e.g. (4, 19) for Season 4. */
    private fun fetchTmdbSeasons(key: String, tvId: String): List<Pair<Int, Int>> {
        return try {
            val detail = getJson("https://api.themoviedb.org/3/tv/${URLEncoder.encode(tvId, "UTF-8")}?api_key=${URLEncoder.encode(key, "UTF-8")}")
            val seasonsArr = detail.optJSONArray("seasons") ?: return emptyList()
            val out = mutableListOf<Pair<Int, Int>>()
            for (i in 0 until seasonsArr.length()) {
                val s = seasonsArr.optJSONObject(i) ?: continue
                val seasonNumber = s.optInt("season_number", 0)
                if (seasonNumber <= 0) continue
                val epCount = s.optInt("episode_count", 0)
                if (epCount > 0) out.add(seasonNumber to epCount)
            }
            out.sortedBy { it.first }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchTmdbProviders(key: String, type: String, id: String, region: String): List<StreamCandidate> {
        return try {
            val json = getJson(
                "https://api.themoviedb.org/3/$type/${URLEncoder.encode(id, "UTF-8")}/watch/providers?api_key=${URLEncoder.encode(key, "UTF-8")}&region=${URLEncoder.encode(region, "UTF-8")}"
            )
            val results = json.optJSONObject("results") ?: return emptyList()
            val regionObj = results.optJSONObject(region.uppercase())
                ?: results.optJSONObject(region) ?: return emptyList()
            val flat = regionObj.optJSONArray("flatrate") ?: JSONArray()
            val out = mutableListOf<StreamCandidate>()
            val fallbackUrl = "https://www.themoviedb.org/$type/$id"
            for (i in 0 until flat.length()) {
                val p = flat.optJSONObject(i) ?: continue
                val name = p.optString("provider_name")
                // TMDB flatrate has no direct watch URL; point to TMDB title page where providers are listed.
                val url = p.optString("link").ifBlank { fallbackUrl }
                if (name.isNotBlank() && url.isNotBlank()) out.add(StreamCandidate(name, url))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Reads the response body. [HttpURLConnection.getErrorStream] is null
     * when the server sent no error body, so error responses must not
     * dereference it blindly (that NPE masked the real HTTP status).
     */
    private fun getJson(urlStr: String): JSONObject {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { it.readBoundedText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code: ${text.take(500)}")
        return parseUntrustedJsonObject(text)
    }

    private fun getJsonArray(urlStr: String): JSONArray {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { it.readBoundedText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code: ${text.take(500)}")
        return parseUntrustedJsonArray(text)
    }

    private fun postJson(urlStr: String, body: JSONObject): JSONObject {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("Accept", "application/json")
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { it.readBoundedText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code: ${text.take(500)}")
        return parseUntrustedJsonObject(text)
    }
}
