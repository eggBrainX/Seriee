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
 * Semantics are exactly the previous in-composition chain: title search
 * (trimmed, case-insensitive), type, status, tag, custom list, rating
 * range (unrated counts as 0), release-year range (undated titles pass
 * unless the range is narrowed; 0f is the unbounded sentinel per side),
 * pinned first, then the selected sort. The wins over the old chain:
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
    val yearFilterActive = yearMin != 0f || yearMax != 0f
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
        if (tagFilter != null && item.tags.none { it.equals(tagFilter, ignoreCase = true) }) continue
        if (listFilter != null && item.lists.none { it.equals(listFilter, ignoreCase = true) }) continue
        if (item.rating.toFloat() !in ratingMin..ratingMax) continue
        if (yearFilterActive) {
            val ts = item.releaseDate
            if (ts != null) {
                val yr = yearByTimestamp!!.getOrPut(ts) { releaseYearOf(ts) }.toFloat()
                val lo = if (yearMin == 0f) yr else yearMin
                val hi = if (yearMax == 0f) yr else yearMax
                if (yr !in lo..hi) continue
            }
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
    }
    return matched.sortedWith(compareByDescending<MediaItem> { it.pinned }.then(secondary))
}
