package com.seriee.app.data

import java.time.LocalDate

/**
 * Pure seasonal-chart logic (issue #425): which AniList season a date
 * falls in, moving between seasons, and ordering chart results.
 * Kept free of Android/Compose so the boundaries are unit-testable.
 */

/** AniList release seasons, in calendar order within a season year. */
enum class AnimeSeason {
    WINTER, SPRING, SUMMER, FALL;

    /** The season [steps] seasons after this one (negative = before). */
    fun shifted(steps: Int): AnimeSeason =
        entries[Math.floorMod(ordinal + steps, entries.size)]
}

/** One cell of the chart: a season of a season year. */
data class SeasonalSelection(val season: AnimeSeason, val year: Int) {

    /** Cache identity for this selection. */
    val cacheKey: String get() = "${season.name}-$year"

    /**
     * The selection [steps] seasons away. AniList counts December as
     * next year's WINTER, so WINTER 2027 follows FALL 2026.
     */
    fun shifted(steps: Int): SeasonalSelection {
        // Long math + clamp: absurd years/steps cannot overflow
        // into a wrapped-around selection (hunt10 L1).
        val total = year.toLong() * AnimeSeason.entries.size +
            season.ordinal + steps.toLong()
        val clampedYear = Math.floorDiv(total, AnimeSeason.entries.size.toLong())
            .coerceIn(1900L, 2200L)
        return SeasonalSelection(
            season = AnimeSeason.entries[
                Math.floorMod(total, AnimeSeason.entries.size.toLong()).toInt()
            ],
            year = clampedYear.toInt(),
        )
    }

    companion object {
        /** Lowest season year the Discover chart stepper allows. */
        const val MIN_CHART_YEAR = 1970

        /**
         * The season containing [date]. December already belongs to
         * next year's WINTER on AniList (the winter season starts in
         * late December / January), matching discoverSeasonal().
         */
        fun current(date: LocalDate = LocalDate.now()): SeasonalSelection = when (date.monthValue) {
            12 -> SeasonalSelection(AnimeSeason.WINTER, date.year + 1)
            1, 2 -> SeasonalSelection(AnimeSeason.WINTER, date.year)
            3, 4, 5 -> SeasonalSelection(AnimeSeason.SPRING, date.year)
            6, 7, 8 -> SeasonalSelection(AnimeSeason.SUMMER, date.year)
            else -> SeasonalSelection(AnimeSeason.FALL, date.year)
        }
    }
}

/** How the chart grid is ordered. */
enum class SeasonalSort {
    POPULARITY, SCORE, AIRING;

    /**
     * Orders [results] for display. Unknown values (popularity/score 0,
     * no known air time) always sink to the bottom instead of floating
     * to the top of an ascending airing sort; ties keep AniList's
     * popularity order (the fetch order), so the grid is stable.
     */
    fun sorted(
        results: List<MetadataResult>,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<MetadataResult> = when (this) {
        POPULARITY -> results.sortedByDescending { it.popularity }
        SCORE -> results.sortedWith(
            compareByDescending<MetadataResult> { it.averageScore }
                .thenByDescending { it.popularity }
        )
        // "Airing soon" means the next FUTURE air/release time. A past
        // releaseAt used to float long-finished titles to the top,
        // ahead of episodes that are actually about to air (#516).
        AIRING -> results.sortedWith(
            compareBy<MetadataResult> { result ->
                listOfNotNull(result.nextAirAt, result.releaseAt)
                    .filter { it > nowMillis }
                    .minOrNull() ?: Long.MAX_VALUE
            }.thenByDescending { it.popularity }
        )
    }
}

/** Type filter for the seasonal chart grid. */
enum class ChartTypeFilter { ALL, SERIES, MOVIE }

/** Which control an active chart filter came from. */
enum class ChartFilterKind { SORT, TYPE, TAG }

/** One non-default chart filter, labelled with its raw value for the UI to localise. */
data class ActiveChartFilter(val kind: ChartFilterKind, val label: String)

/** Non-default filters in display order (sort, type, tag). */
internal fun activeChartFilters(
    sort: SeasonalSort,
    type: ChartTypeFilter,
    tag: String?,
): List<ActiveChartFilter> = buildList {
    if (sort != SeasonalSort.POPULARITY) add(ActiveChartFilter(ChartFilterKind.SORT, sort.name))
    if (type != ChartTypeFilter.ALL) add(ActiveChartFilter(ChartFilterKind.TYPE, type.name))
    tag?.let { add(ActiveChartFilter(ChartFilterKind.TAG, it)) }
}

/** AniList tag rank below which a community tag is not offered as a filter. */
internal const val MIN_COMMUNITY_TAG_RANK = 80

/** Every tag a chart result can be filtered by: genres, then community tags. */
internal fun MetadataResult.allTagNames(): List<String> = tags + communityTags

/** Distinct, sorted, non-blank tags present in [results], keeping source casing. */
internal fun chartTagOptions(results: List<MetadataResult>): List<String> =
    results.asSequence()
        .flatMap { it.allTagNames().asSequence() }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase(java.util.Locale.ROOT) }
        .sortedBy { it.lowercase(java.util.Locale.ROOT) }
        .toList()

/** Narrows [results] by type and tag, preserving their existing order. */
internal fun filterChartResults(
    results: List<MetadataResult>,
    type: ChartTypeFilter,
    tag: String?,
): List<MetadataResult> {
    // Format-aware (#516): AniList OVA/ONA/SPECIAL/MUSIC entries are
    // mapped to MediaType.Series for the library, but they are not TV
    // series, so "Series" here means TV/TV_SHORT only. A missing format
    // (non-AniList rows) falls back to the mapped type.
    val byType = when (type) {
        ChartTypeFilter.ALL -> results
        ChartTypeFilter.SERIES -> results.filter {
            when (it.format?.uppercase()) {
                null, "" -> it.type == MediaType.Series
                "TV", "TV_SHORT" -> true
                else -> false
            }
        }
        ChartTypeFilter.MOVIE -> results.filter {
            it.format?.uppercase() == "MOVIE" ||
                (it.format.isNullOrBlank() && it.type == MediaType.Movie)
        }
    }
    val wanted = tag?.trim()
    if (wanted.isNullOrEmpty()) return byType
    return byType.filter { result ->
        result.allTagNames().any { it.trim().equals(wanted, ignoreCase = true) }
    }
}

/**
 * The single corner badge for a chart card, first match wins:
 * TOP (most popular on screen), HOT (airing now), NEW (released this
 * season), S{n} (a continuation), then the source format.
 */
internal fun chartBadge(
    result: MetadataResult,
    isTopPopularity: Boolean,
    today: LocalDate = LocalDate.now(),
    viewedSelection: SeasonalSelection? = null,
    now: Long = System.currentTimeMillis(),
): String? {
    if (isTopPopularity) return "TOP"
    // HOT only when the next episode is actually imminent (within a
    // week, not in the past and not months away) (#516).
    val zone = java.time.ZoneId.systemDefault()
    // Hunt10 L2: HOT is the next 7 calendar days from NOW — an
    // episode that aired this morning is not "not in the past", and
    // a fixed 7x24h window drifts across DST.
    val hotUntil = today.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
    val nextAirAt = result.nextAirAt
    if (nextAirAt != null && nextAirAt >= now && nextAirAt <= hotUntil) {
        return "HOT"
    }
    val released = result.releaseAt?.let {
        java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
    }
    // NEW is relative to the season being viewed, not today's season:
    // browsing a past season should still mark that season's debuts.
    val reference = viewedSelection ?: SeasonalSelection.current(today)
    if (released != null && SeasonalSelection.current(released) == reference) {
        return "NEW"
    }
    val seasonNo = result.seasonNumbers.firstOrNull() ?: 1
    if (seasonNo > 1) return "S$seasonNo"
    return when (result.format?.uppercase()) {
        "TV", "TV_SHORT" -> "TV"
        "MOVIE" -> "MOV"
        "OVA" -> "OVA"
        "ONA" -> "ONA"
        "SPECIAL" -> "SP"
        else -> null
    }
}

/** `★ 8.4` for AniList's 0-100 score, one decimal and locale-independent; null when unrated. */
internal fun chartScoreLabel(score: Int): String? =
    if (score <= 0) null
    else "★ ${String.format(java.util.Locale.US, "%.1f", score.coerceAtMost(100) / 10.0)}"

/** Chart grid columns: only 2 or 3 are valid; anything else falls back to 3. */
internal fun chartGridColumns(stored: Int): Int = if (stored == 2) 2 else 3

/**
 * Selectable chart years, newest first, from [SeasonalSelection.MIN_CHART_YEAR]
 * to one year past [currentSeasonYear] (the same ceiling the chevrons use).
 */
internal fun chartYears(currentSeasonYear: Int): List<Int> =
    (SeasonalSelection.MIN_CHART_YEAR..currentSeasonYear + 1).reversed().toList()

/**
 * The grid and its tag options in one pass. Options come from [allResults],
 * never from the filtered grid, so narrowing the grid cannot hide tags the
 * user may want to switch to.
 */
internal fun chartView(
    allResults: List<MetadataResult>,
    sort: SeasonalSort,
    type: ChartTypeFilter,
    tag: String?,
): Pair<List<MetadataResult>, List<String>> =
    filterChartResults(sort.sorted(allResults), type, tag) to chartTagOptions(allResults)

/**
 * Merges successive AniList chart pages into one lineup, dropping
 * repeated (source, type, sourceId) rows if pages overlap. Rows with a
 * blank sourceId have no identity to dedupe on and are all kept.
 */
internal fun mergeChartPages(pages: List<List<MetadataResult>>): List<MetadataResult> =
    pages.flatten().withIndex().distinctBy { (index, result) ->
        if (result.sourceId.isBlank()) "blank-$index"
        else "${result.source}-${result.type}-${result.sourceId}"
    }.map { it.value }
