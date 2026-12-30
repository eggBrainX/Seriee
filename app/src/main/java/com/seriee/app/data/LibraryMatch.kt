package com.seriee.app.data

/**
 * Finds the library entry [result] was added as.
 *
 * Exact identity is (source, type, sourceId). The cross-source
 * fallback matches normalised title/alt-title + type + compatible
 * year AND compatible season identity (hunt10 H1): owning Cour 1
 * must not mark Cour 2 "In library" or let its removal delete
 * Cour 1. Generic alt-titles ("Season 2" synonyms) never match.
 */
internal fun findLibraryItem(items: List<MediaItem>, result: MetadataResult): MediaItem? {
    if (result.sourceId.isNotBlank()) {
        items.firstOrNull {
            it.source == result.source && it.sourceId == result.sourceId && it.type == result.type
        }?.let { return it }
    }
    val resultKeys = titleKeys(result.title, result.altTitles)
    if (resultKeys.isEmpty()) return null
    val resultYear = result.year.trim().toIntOrNull()
    val resultSeason = detectSeasonNumber(result.title, result.altTitles, null)
    return items.firstOrNull { item ->
        item.type == result.type &&
            titleKeys(item.title, item.altTitles).any { it in resultKeys } &&
            yearsCompatible(resultYear, libraryItemYear(item)) &&
            seasonsCompatible(resultSeason, item)
    }
}

/** Season identity of a library entry: linked season + season rows. */
internal fun libraryItemSeasons(item: MediaItem): Set<Int> =
    (item.effectiveSeasons.map { it.number.coerceAtLeast(1) } +
        listOfNotNull(item.linkedSeason)).toSet()

internal fun seasonsCompatible(resultSeason: Int?, item: MediaItem): Boolean {
    val itemSeasons = libraryItemSeasons(item)
    val linked = item.linkedSeason
    return when {
        // A later-season/cour entry only matches an entry that
        // actually holds that season.
        resultSeason != null && resultSeason > 1 ->
            resultSeason in itemSeasons
        // A base/Season-1 entry does not match an entry linked to a
        // later season alone.
        linked != null && linked > 1 && itemSeasons == setOf(linked) -> false
        else -> true
    }
}

internal class LibraryMatchIndex(items: List<MediaItem>) {
    private val exactKeys: Set<Triple<String, String, MediaType>> = items.asSequence()
        .filter { it.sourceId.isNotBlank() }
        .map { Triple(it.source, it.sourceId, it.type) }
        .toHashSet()

    private data class TitleEntry(val year: Int?, val item: MediaItem)

    private val titleEntries: Map<Pair<MediaType, String>, List<TitleEntry>> = buildMap {
        items.forEach { item ->
            titleKeys(item.title, item.altTitles).forEach { key ->
                val mapKey = item.type to key
                this[mapKey] = (this[mapKey] ?: emptyList()) +
                    TitleEntry(libraryItemYear(item), item)
            }
        }
    }

    fun contains(result: MetadataResult): Boolean {
        if (result.sourceId.isNotBlank() &&
            Triple(result.source, result.sourceId, result.type) in exactKeys
        ) {
            return true
        }
        val resultYear = result.year.trim().toIntOrNull()
        val resultSeason = detectSeasonNumber(result.title, result.altTitles, null)
        return titleKeys(result.title, result.altTitles).any { key ->
            titleEntries[result.type to key]?.any { entry ->
                yearsCompatible(resultYear, entry.year) &&
                    seasonsCompatible(resultSeason, entry.item)
            } == true
        }
    }
}

/** Normalised title key: lowercase alphanumerics only, single-spaced. */
internal fun normalizeTitleKey(title: String): String =
    title.lowercase(java.util.Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

private val GENERIC_TITLE_KEY = Regex(
    "^(season|part|cour) [0-9]+$|^[0-9]+(st|nd|rd|th) (season|cour)$"
)

private fun titleKeys(title: String, altTitles: List<String>): Set<String> =
    (listOf(title) + altTitles)
        .map { normalizeTitleKey(it) }
        .filter { it.isNotEmpty() && !GENERIC_TITLE_KEY.matches(it) }
        .toHashSet()

private fun libraryItemYear(item: MediaItem): Int? =
    ReleaseSchedules.releaseYear(item)

private fun yearsCompatible(a: Int?, b: Int?): Boolean =
    a == null || b == null || a == b
