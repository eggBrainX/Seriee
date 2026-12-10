package com.seriee.app.data

/**
 * Three-way merge for whole-list saves (#169).
 *
 * The ViewModel edits its in-memory snapshot while the widget can change
 * storage underneath it (split-screen, launcher overlay, slow writer queue).
 * Saving the ViewModel's list verbatim would silently drop the widget's
 * increment, so a save that detects an external change merges instead:
 * [base] is the snapshot the local edit started from, [local] the edited
 * list, [remote] the newest stored list.
 *
 * Items merge per id: an entry the local edit did not touch takes the remote
 * version (the widget increment survives); an entry the local edit changed
 * or deleted wins over a concurrent remote change to that same entry
 * (per-item last-writer-wins instead of whole-library last-writer-wins);
 * entries added remotely that the local snapshot never knew are kept.
 */
object LibraryMerge {

    fun mergeItems(
        base: List<MediaItem>,
        local: List<MediaItem>,
        remote: List<MediaItem>,
    ): List<MediaItem> {
        val baseById = base.associateBy { it.id }
        val remoteById = remote.associateBy { it.id }
        val merged = ArrayList<MediaItem>(local.size + remote.size)
        for (item in local) {
            val baseItem = baseById[item.id]
            when {
                // Local addition (or both sides added the same id): local wins.
                baseItem == null -> merged.add(item)
                // Local edit changed this entry: it wins over any concurrent
                // remote change to the same entry.
                item != baseItem -> merged.add(item)
                // Untouched locally: take the remote version, unless the
                // remote side deleted it.
                else -> remoteById[item.id]?.let { merged.add(it) }
            }
        }
        // External additions the local snapshot never knew about. Entries in
        // base but not local were deleted locally and stay deleted, even if
        // the remote side changed them in the meantime.
        val localIds = local.mapTo(HashSet()) { it.id }
        for (item in remote) {
            if (item.id !in baseById && item.id !in localIds) merged.add(item)
        }
        return merged
    }

    /**
     * History merge: the local list plus events the remote side appended
     * since [base] (count-aware, so duplicate-valued events are handled).
     * Local removals relative to [base] stay removed. Explicit whole-history
     * operations (clear, restore) do not go through here.
     */
    fun mergeHistory(
        base: List<WatchEvent>,
        local: List<WatchEvent>,
        remote: List<WatchEvent>,
    ): List<WatchEvent> {
        val baseCounts = base.groupingBy { it }.eachCount().toMutableMap()
        val remoteAdditions = ArrayList<WatchEvent>()
        for (event in remote) {
            val remaining = baseCounts[event] ?: 0
            if (remaining > 0) baseCounts[event] = remaining - 1
            else remoteAdditions.add(event)
        }
        if (remoteAdditions.isEmpty()) return local
        return WatchHistoryRules.trim(local + remoteAdditions)
    }
}
