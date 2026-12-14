package com.seriee.app.data

/**
 * Franchise/collection grouping for the Library (issue #430).
 *
 * A title belongs to a collection when either:
 *  - the user assigned one manually ([MediaItem.collection] non-blank), or
 *  - its base title matches another title's base title after stripping
 *    season/part/cour/movie suffixes ("Frieren Season 2", "Frieren: Part 2"
 *    and "Frieren the Movie" all reduce to "frieren").
 *
 * Only groups of two or more become collections; a lone title always stays
 * a normal card, so turning the view on never hides anything behind a
 * one-item folder. Manual assignment wins over the heuristic, and a manual
 * collection with a single member still renders as a plain card until a
 * second title joins it.
 */
data class TitleCollection(
    /** Stable key: "manual:<lowercase name>" or "auto:<base title>". */
    val key: String,
    /** Display name: the manual name, or the shortest member title's base. */
    val name: String,
    val items: List<MediaItem>,
    val manual: Boolean
) {
    val watchedEpisodes: Int get() = items.sumOf { it.watchedEpisodes }
    val totalEpisodes: Int get() = items.sumOf { it.totalEpisodes }
    val percent: Int
        get() = if (totalEpisodes <= 0) 0
        else Math.round(watchedEpisodes * 100f / totalEpisodes).coerceIn(0, 100)
    val fraction: Float
        get() = if (totalEpisodes <= 0) 0f
        else (watchedEpisodes.toFloat() / totalEpisodes).coerceIn(0f, 1f)
}

/** One Library entry when collection view is on. */
sealed interface LibraryEntry {
    data class Single(val item: MediaItem) : LibraryEntry
    data class Group(val collection: TitleCollection) : LibraryEntry
}

private val SEASON_SUFFIX = Regex(
    """[\s:–—-]+(season|series|part|cour|chapter|volume|vol\.?|episode)\s*(\d{1,3}|[ivx]{1,5})\s*$""",
    RegexOption.IGNORE_CASE
)
private val ORDINAL_SEASON_SUFFIX = Regex(
    """[\s:–—-]+(\d{1,3}(st|nd|rd|th)|first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth)\s+(season|series|cour)\s*$""",
    RegexOption.IGNORE_CASE
)
private val TRAILING_SUFFIX_WORDS = Regex(
    """[\s:–—-]+(the\s+movie|movie|film|final\s+season|new\s+season|season|series|part|cour|ova|ona|special|specials|recap|remake|remastered|uncut|director'?s\s+cut)\s*$""",
    RegexOption.IGNORE_CASE
)
// Whitespace separator required: a hyphenated number ("9-1-1") is part
// of the title, not a sequel number.
private val TRAILING_NUMBER = Regex("""\s+\d{1,3}\s*$""")

/** Bases that are just a generic word: never auto-group under them. */
private val GENERIC_BASE_WORDS = setOf(
    "the", "a", "an", "movie", "film", "special", "specials", "ova", "ona",
    "recap", "remake", "remastered",
)
private val TRAILING_YEAR = Regex("""\s*\(\d{4}\)\s*$""")

/**
 * Reduces a title to its franchise base for grouping: lowercased, with
 * season/part/cour/movie suffixes and trailing years/numbers stripped
 * repeatedly ("Show Season 2 Part 2" -> "show"). A title that is only a
 * suffix keeps its full form so it can still match an identical title.
 */
fun franchiseBaseTitle(title: String): String {
    var base = title.trim().lowercase()
        .replace(Regex("""\s+"""), " ")
        .trim(' ', ':', '-', '–', '—')
    repeat(4) {
        val next = base
            .replace(TRAILING_YEAR, "")
            .replace(SEASON_SUFFIX, "")
            .replace(ORDINAL_SEASON_SUFFIX, "")
            .replace(TRAILING_SUFFIX_WORDS, "")
            .replace(TRAILING_NUMBER, "")
            .trim(' ', ':', '-', '–', '—')
        // Stop when stripping would leave nothing, or a letter-less
        // fragment ("2024 2" -> "2024"): that remainder is not a base.
        if (next == base || next.isBlank() || next.none { it.isLetter() }) return base
        base = next
    }
    return base
}

/**
 * Auto-group key for [item], forcing a per-item single when the base is
 * blank, letter-less (purely numeric titles), or a lone generic word —
 * those would otherwise collide unrelated titles into one collection.
 */
private fun autoGroupKey(item: MediaItem): String {
    val base = franchiseBaseTitle(item.title)
    return if (base.isBlank() || base in GENERIC_BASE_WORDS || base.none { it.isLetter() }) {
        "auto-single:${item.id}"
    } else {
        "auto:$base"
    }
}

/** Display form of a base title: the shortest member title, suffix-stripped. */
private fun displayName(items: List<MediaItem>): String {
    val shortest = items.minByOrNull { it.title.length } ?: return ""
    // Re-run the stripper on the original casing by trimming the same
    // number of characters the lowercase base lost from the end is fragile
    // with case folding; instead strip suffixes from the original directly.
    var name = shortest.title.trim()
    repeat(4) {
        val next = name
            .replace(TRAILING_YEAR, "")
            .replace(SEASON_SUFFIX, "")
            .replace(ORDINAL_SEASON_SUFFIX, "")
            .replace(TRAILING_SUFFIX_WORDS, "")
            .replace(TRAILING_NUMBER, "")
            .trim(' ', ':', '-', '–', '—')
        if (next == name || next.isBlank()) return name
        name = next
    }
    return name
}

/**
 * Groups [items] into library entries preserving input order: an entry
 * appears at the position of its first member, members keep input order.
 */
fun groupIntoCollections(items: List<MediaItem>): List<LibraryEntry> {
    val groups = LinkedHashMap<String, MutableList<MediaItem>>()
    val manualKeys = HashSet<String>()
    for (item in items) {
        val manual = item.collection.trim()
        val key = if (manual.isNotEmpty()) {
            manualKeys += "manual:${manual.lowercase()}"
            "manual:${manual.lowercase()}"
        } else {
            autoGroupKey(item)
        }
        groups.getOrPut(key) { mutableListOf() } += item
    }
    val emitted = HashSet<String>()
    val entries = mutableListOf<LibraryEntry>()
    for (item in items) {
        val manual = item.collection.trim()
        val key = if (manual.isNotEmpty()) "manual:${manual.lowercase()}"
        else autoGroupKey(item)
        if (!emitted.add(key)) continue
        val members = groups.getValue(key)
        if (members.size < 2) {
            entries += LibraryEntry.Single(members.single())
        } else {
            entries += LibraryEntry.Group(
                TitleCollection(
                    key = key,
                    name = if (key in manualKeys) members.first().collection.trim()
                    else displayName(members),
                    items = members.toList(),
                    manual = key in manualKeys
                )
            )
        }
    }
    return entries
}

/**
 * Flat id order with the collection [key] moved one entry up
 * ([direction] -1) or down (+1) among [entries], its members travelling
 * as one block (issue #462). Null when the collection is absent or
 * already at that end. The result is a visible-order list for
 * applyVisibleOrder, so titles hidden by filters keep their slots.
 */
fun movedCollectionOrder(
    entries: List<LibraryEntry>,
    key: String,
    direction: Int,
): List<String>? {
    if (direction == 0) return null
    val index = entries.indexOfFirst {
        it is LibraryEntry.Group && it.collection.key == key
    }
    if (index < 0) return null
    val target = index + if (direction < 0) -1 else 1
    if (target !in entries.indices) return null
    val blocks = entries.map { entry ->
        when (entry) {
            is LibraryEntry.Single -> listOf(entry.item.id)
            is LibraryEntry.Group -> entry.collection.items.map { it.id }
        }
    }.toMutableList()
    val block = blocks.removeAt(index)
    blocks.add(target, block)
    return blocks.flatten()
}
