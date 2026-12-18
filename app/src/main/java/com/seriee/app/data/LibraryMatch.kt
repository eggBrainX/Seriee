package com.seriee.app.data

/**
 * Finds the library entry [result] was added as.
 *
 * Exact identity is (source, type, sourceId) — type is part of it
 * because TMDB movie and TV ids share the numeric space, so owning
 * movie 123 must not match TV 123. When there is no exact match, a
 * cross-source fallback (#516) recognises the same title added from
 * another source (e.g. TMDB vs AniList) by normalised title/alt-title
 * plus type, with release years required to agree when both sides
 * know theirs — so a remake sharing a name is not swallowed.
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
    return items.firstOrNull { item ->
        item.type == result.type &&
            titleKeys(item.title, item.altTitles).any { it in resultKeys } &&
            yearsCompatible(resultYear, libraryItemYear(item))
    }
}

/**
 * Precomputed "already in library" lookup for result grids (#516):
 * exact keys plus normalised-title keys mapped to the release years
 * seen for them, so each card is an O(1) check instead of a library
 * scan with re-normalisation per card.
 */
internal class LibraryMatchIndex(items: List<MediaItem>) {
    private val exactKeys: Set<Triple<String, String, MediaType>> = items.asSequence()
        .filter { it.sourceId.isNotBlank() }
        .map { Triple(it.source, it.sourceId, it.type) }
        .toHashSet()

    // (type, normalised title) -> release years (null = unknown year).
    private val titleYears: Map<Pair<MediaType, String>, List<Int?>> = buildMap {
        items.forEach { item ->
            titleKeys(item.title, item.altTitles).forEach { key ->
                val mapKey = item.type to key
                this[mapKey] = (this[mapKey] ?: emptyList()) + libraryItemYear(item)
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
        return titleKeys(result.title, result.altTitles).any { key ->
            titleYears[result.type to key]?.any { yearsCompatible(resultYear, it) } == true
        }
    }
}

/** Normalised title key: lowercase alphanumerics only, single-spaced. */
internal fun normalizeTitleKey(title: String): String =
    title.lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

private fun titleKeys(title: String, altTitles: List<String>): Set<String> =
    (listOf(title) + altTitles)
        .map { normalizeTitleKey(it) }
        .filter { it.isNotEmpty() }
        .toHashSet()

private fun libraryItemYear(item: MediaItem): Int? = item.releaseDate?.let {
    java.time.Instant.ofEpochMilli(it)
        .atZone(java.time.ZoneId.systemDefault()).year
}

private fun yearsCompatible(a: Int?, b: Int?): Boolean =
    a == null || b == null || a == b
