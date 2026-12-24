package com.seriee.app.data

/**
 * Custom-list editing as pure functions over the library (easy
 * share-list flow): create/edit a list from a multi-select picker,
 * duplicate it, and read its members back in the saved order.
 *
 * A list is still just a name on [MediaItem.lists] plus a per-list
 * position in [MediaItem.listPositions] (keyed by lowercased name),
 * so existing lists, backups, and the shared-list wire format keep
 * working unchanged. Names match case-insensitively, like everywhere
 * else lists are compared.
 */
object CustomLists {

    const val MAX_NAME_CHARS = 80

    /** Every custom list name in use, sorted (first-seen casing kept). */
    fun names(items: List<MediaItem>): List<String> =
        items.flatMap { it.lists }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }

    /** Members of [listName] in saved drag order, then library order. */
    fun members(listName: String, items: List<MediaItem>): List<MediaItem> {
        val key = listName.trim().lowercase()
        if (key.isEmpty()) return emptyList()
        return items
            .filter { item -> item.lists.any { it.trim().lowercase() == key } }
            .sortedBy { it.listPositions[key] ?: Int.MAX_VALUE }
    }

    /**
     * Makes [orderedIds] exactly the membership of [name] (in that
     * order), creating the list if needed. When [originalName] names
     * a different existing list this is a rename: members not kept in
     * [orderedIds] lose the old name too. Titles outside the
     * selection keep their other lists untouched.
     */
    fun save(
        items: List<MediaItem>,
        name: String,
        orderedIds: List<String>,
        originalName: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): List<MediaItem> {
        val cleanName = name.trim().take(MAX_NAME_CHARS)
        if (cleanName.isEmpty()) return items
        val key = cleanName.lowercase()
        val originalKey = originalName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val positions = orderedIds.distinct().withIndex()
            .associate { (index, id) -> id to index }
        return items.map { item ->
            val position = positions[item.id]
            val hadNew = item.lists.any { it.trim().lowercase() == key }
            val hadOriginal = originalKey != null &&
                item.lists.any { it.trim().lowercase() == originalKey }
            val nextLists = when {
                position != null -> {
                    // Selected: drop the old name on rename, ensure the
                    // (possibly re-cased) new name is present once.
                    val kept = item.lists.filterNot {
                        val k = it.trim().lowercase()
                        k == key || (originalKey != null && originalKey != key && k == originalKey)
                    }
                    kept + cleanName
                }
                hadNew || hadOriginal -> item.lists.filterNot {
                    val k = it.trim().lowercase()
                    k == key || k == originalKey
                }
                else -> item.lists
            }
            val nextPositions = item.listPositions.toMutableMap().apply {
                if (originalKey != null && originalKey != key) remove(originalKey)
                if (position != null) put(key, position) else remove(key)
            }
            if (nextLists == item.lists && nextPositions == item.listPositions) item
            else item.copy(
                lists = nextLists,
                listPositions = nextPositions,
                updatedAt = nowMs,
            )
        }
    }

    /**
     * Copies [from] to [to] with the same members and order. Returns
     * the library unchanged when the source is empty/missing or the
     * target name is blank or already taken.
     */
    fun duplicate(
        items: List<MediaItem>,
        from: String,
        to: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<MediaItem> {
        val cleanTo = to.trim().take(MAX_NAME_CHARS)
        if (cleanTo.isEmpty()) return items
        if (names(items).any { it.equals(cleanTo, ignoreCase = true) }) return items
        val memberIds = members(from, items).map { it.id }
        if (memberIds.isEmpty()) return items
        return save(items, cleanTo, memberIds, nowMs = nowMs)
    }

    /** A free "Name copy" / "Name copy 2" … variant for duplicating. */
    fun copyName(items: List<MediaItem>, from: String, copySuffix: String): String {
        val taken = names(items).map { it.lowercase() }.toSet()
        val base = "${from.trim()} $copySuffix".trim().take(MAX_NAME_CHARS)
        if (base.lowercase() !in taken) return base
        var n = 2
        while (true) {
            // Shrink the stem as the numbered suffix grows: appending
            // to an already-max-length base truncated back to the
            // same candidate forever when that candidate was taken.
            val suffix = " $n"
            val candidate = base.take(MAX_NAME_CHARS - suffix.length).trimEnd() + suffix
            if (candidate.lowercase() !in taken) return candidate
            n++
        }
    }
}
