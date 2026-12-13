package com.seriee.app.data

/**
 * Round-3 #16: export any list as a poster-grid image.
 *
 * Pure selection/layout/text logic, kept free of Android types so it is
 * unit-testable; rendering lives in ui/ShareListPoster.kt.
 */

/** Where the exported titles come from. */
sealed interface ListExportSource {
    /** A user-defined custom list, matched case-insensitively. */
    data class CustomList(val name: String) : ListExportSource

    /** Every title with this watch status. */
    data class Status(val status: WatchStatus) : ListExportSource

    /** A tag/genre, matched case-insensitively. */
    data class Tag(val name: String) : ListExportSource
}

/** Most posters one grid image carries (4 columns x 6 rows). */
const val LIST_POSTER_MAX = 24

/**
 * Titles for [source], best first: pinned, then highest rating, then most
 * recently updated, then title — deterministic for equal inputs so the
 * same list always exports the same grid.
 */
fun listExportItems(items: List<MediaItem>, source: ListExportSource): List<MediaItem> {
    val selected = when (source) {
        is ListExportSource.CustomList -> items.filter { item ->
            item.lists.any { it.trim().equals(source.name.trim(), ignoreCase = true) }
        }
        is ListExportSource.Status -> items.filter { it.status == source.status }
        is ListExportSource.Tag -> items.filter { item ->
            item.tags.any { it.trim().equals(source.name.trim(), ignoreCase = true) }
        }
    }
    return selected.sortedWith(
        compareByDescending<MediaItem> { it.pinned }
            .thenByDescending { it.rating }
            .thenByDescending { it.updatedAt }
            .thenBy { it.title.lowercase() }
            .thenBy { it.id }
    )
}

/** Distinct custom-list names present in the library, sorted for display. */
fun listExportListNames(items: List<MediaItem>): List<String> =
    items.flatMap { it.lists }.map { it.trim() }.filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

/** Distinct tag/genre names present in the library, sorted for display. */
fun listExportTagNames(items: List<MediaItem>): List<String> =
    items.flatMap { it.tags }.map { it.trim() }.filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

/** Grid columns for [count] posters: near-square, at most 4 across. */
fun listPosterColumns(count: Int): Int = when {
    count <= 1 -> 1
    count <= 4 -> 2
    count <= 9 -> 3
    else -> 4
}

/**
 * Plain-text version of the export: heading, numbered titles with rating
 * stars when rated, and a footer. [heading] and [footer] are localised by
 * the caller; titles are never altered.
 */
fun buildListExportText(heading: String, items: List<MediaItem>, footer: String): String {
    val lines = mutableListOf(heading, "")
    items.forEachIndexed { index, item ->
        val stars = if (item.rating > 0) " " + "★".repeat(item.rating.coerceIn(1, 5)) else ""
        lines += "${index + 1}. ${item.title}$stars"
    }
    lines += ""
    lines += footer
    return lines.joinToString("\n")
}
