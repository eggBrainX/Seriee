package com.seriee.app.ui

import androidx.annotation.StringRes
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import java.util.Calendar

internal enum class LibrarySort(@StringRes val labelRes: Int) {
    RECENT(R.string.sort_recent),
    TITLE(R.string.sort_title),
    RATING(R.string.sort_rating),
    PROGRESS(R.string.sort_progress),
    MANUAL(R.string.sort_manual),
}

/**
 * Collapse distance to restore once the filter block is first measured
 * after a recreation (rotation / process death, issue #555). The saved
 * px value belongs to the old density/viewport, so the saved fraction
 * of the old height wins; a legacy save with px but no fraction was
 * collapsed, so it restores fully collapsed instead of stranding the
 * block expanded with collapse permanently dead.
 */
internal fun restoredFilterCollapsePx(
    savedPx: Float,
    savedFraction: Float,
    measuredHeightPx: Int
): Float {
    if (measuredHeightPx <= 0) return savedPx.coerceAtLeast(0f)
    val height = measuredHeightPx.toFloat()
    return when {
        savedFraction > 0f -> (savedFraction.coerceIn(0f, 1f) * height)
        savedPx > 0f -> height
        else -> 0f
    }
}

internal fun releaseYearOf(ts: Long): Int {
    val cal = Calendar.getInstance()
    cal.timeInMillis = ts
    return cal.get(Calendar.YEAR)
}

/**
 * Library filter + sort as one pure pass, extracted from composition so
 * the screen can run it debounced on a background dispatcher instead of
 * re-filtering on the main thread for every keystroke and slider tick.
 *
 * Semantics: title search (trimmed, case-insensitive), type, status,
 * tag, custom list, rating range, release-year range, pinned first, then
 * the selected sort. A narrowed rating range (min > 0 or max < 5, the
 * slider's full span) excludes unrated titles: "0-4 stars" means rated
 * titles up to 4, not "everything except 5-star" (#364). Likewise an
 * active year range (either side set; 0f is the unbounded sentinel per
 * side) excludes undated titles, which cannot be shown to fall inside
 * the range (#364). On the full rating range / with no year range set,
 * unrated and undated titles pass as before. The wins over the old chain:
 * one pass instead of seven, the query needle lowercased once,
 * each title lowercased at most once (shared by search and title sort
 * instead of once per sort comparison), and release years memoized per
 * timestamp instead of a fresh [Calendar] per title per pass.
 */
internal fun filterLibraryItems(
    list: List<MediaItem>,
    query: String,
    typeFilter: Int,
    statusFilter: LibraryFilter,
    tagFilter: String?,
    listFilter: String?,
    sortBy: LibrarySort,
    ratingMin: Float,
    ratingMax: Float,
    yearMin: Float,
    yearMax: Float
): List<MediaItem> {
    val needle = query.trim().lowercase()
    // Tag/list chips are built from trimmed values (hunt8 D4), so the
    // predicate must trim both sides too: a title stored with a padded
    // " Action " tag has to match the Action chip it produced, instead
    // of the chip selecting a value that matches nothing.
    val tagNeedle = tagFilter?.trim()
    val listNeedle = listFilter?.trim()
    val yearFilterActive = yearMin != 0f || yearMax != 0f
    // Normalise a corrupt/restored range (hunt8 D15) and clamp the
    // item rating too: a crafted rating outside 0..5 must not hide
    // a title even on the full range.
    val ratingLo = ratingMin.coerceIn(0f, 5f)
    val ratingHi = ratingMax.coerceIn(ratingLo, 5f)
    val ratingNarrowed = ratingLo > 0f || ratingHi < 5f
    val needLowerTitles = needle.isNotEmpty() || sortBy == LibrarySort.TITLE
    val lowerTitles = if (needLowerTitles) HashMap<String, String>(list.size) else null
    val yearByTimestamp = if (yearFilterActive) HashMap<Long, Int>() else null

    val matched = ArrayList<MediaItem>(list.size)
    for (item in list) {
        if (needle.isNotEmpty()) {
            val lower = item.title.lowercase()
            lowerTitles?.put(item.id, lower)
            if (needle !in lower) continue
        }
        when (typeFilter) {
            1 -> if (item.type != MediaType.Series) continue
            2 -> if (item.type != MediaType.Movie) continue
        }
        if (!statusFilter.matches(item)) continue
        if (tagNeedle != null && item.tags.none { it.trim().equals(tagNeedle, ignoreCase = true) }) continue
        if (listNeedle != null && item.lists.none { it.trim().equals(listNeedle, ignoreCase = true) }) continue
        if (ratingNarrowed && item.rating == 0) continue
        if (item.rating.coerceIn(0, 5).toFloat() !in ratingLo..ratingHi) continue
        if (yearFilterActive) {
            val ts = item.releaseDate ?: continue
            val yr = yearByTimestamp!!.getOrPut(ts) { releaseYearOf(ts) }.toFloat()
            val lo = if (yearMin == 0f) yr else yearMin
            val hi = if (yearMax == 0f) yr else yearMax
            if (yr !in lo..hi) continue
        }
        matched.add(item)
    }

    val secondary: Comparator<MediaItem> = when (sortBy) {
        LibrarySort.RECENT -> compareByDescending { it.updatedAt }
        LibrarySort.TITLE -> compareBy {
            lowerTitles?.get(it.id) ?: it.title.lowercase().also { lower ->
                lowerTitles?.put(it.id, lower)
            }
        }
        LibrarySort.RATING ->
            compareByDescending<MediaItem> { it.rating }.thenByDescending { it.updatedAt }
        LibrarySort.PROGRESS ->
            compareByDescending<MediaItem> { it.fraction }.thenByDescending { it.updatedAt }
        // Manual order is the stored list order itself; the comparator
        // is never consulted for MANUAL (see below).
        LibrarySort.MANUAL -> compareBy { 0 }
    }
    // MANUAL (#440) is the user's own drag order: no pinned partition,
    // matched titles keep their stored positions exactly.
    if (sortBy == LibrarySort.MANUAL) return matched
    return matched.sortedWith(compareByDescending<MediaItem> { it.pinned }.then(secondary))
}

/**
 * Per-status counts for the Library filter menu, computed against every
 * other active filter (search, type, tag, list, rating, year) but not the
 * status selection itself, so each count matches what choosing that
 * status would actually show (#364). One [filterLibraryItems] pass with
 * [LibraryFilter.All], then a count per status over the survivors.
 */
internal fun libraryStatusCounts(
    list: List<MediaItem>,
    query: String,
    typeFilter: Int,
    tagFilter: String?,
    listFilter: String?,
    ratingMin: Float,
    ratingMax: Float,
    yearMin: Float,
    yearMax: Float
): Map<LibraryFilter, Int> {
    val base = filterLibraryItems(
        list, query, typeFilter, LibraryFilter.All, tagFilter, listFilter,
        LibrarySort.RECENT, ratingMin, ratingMax, yearMin, yearMax
    )
    return libraryFilters.associateWith { base.countMatching(it) }
}
