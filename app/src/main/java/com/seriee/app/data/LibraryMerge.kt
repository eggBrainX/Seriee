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
        // Order is an edit too: a remote reorder used to be silently
        // lost because the merged list always followed local order.
        // When the local side did not reorder relative to base, adopt
        // the remote order (local-only additions keep their relative
        // place at the end); a local reorder wins as before.
        val baseOrder = base.map { it.id }
        val localCommon = local.map { it.id }.filter { it in baseById }
        val baseCommonLocal = baseOrder.filter { it in localIds }
        val remoteIds = remote.mapTo(HashSet()) { it.id }
        val remoteCommon = remote.map { it.id }.filter { it in baseById }
        val baseCommonRemote = baseOrder.filter { it in remoteIds }
        if (localCommon == baseCommonLocal && remoteCommon != baseCommonRemote) {
            val remoteRank = remote.withIndex().associate { (i, item) -> item.id to i }
            return merged.sortedBy { remoteRank[it.id] ?: Int.MAX_VALUE }
        }
        return merged
    }

    /**
     * History merge: the local list plus events the remote side appended
     * since [base] (count-aware, so duplicate-valued events are handled),
     * plus remote edits/removals of events the local side left untouched.
     * Local removals relative to [base] stay removed. Explicit whole-history
     * operations (clear, restore) do not go through here.
     */
    fun mergeHistory(
        base: List<WatchEvent>,
        local: List<WatchEvent>,
        remote: List<WatchEvent>,
    ): List<WatchEvent> {
        // Remote edits to existing events (count changed by an undo
        // jump, or the event removed) used to be lost: only remote
        // additions were merged, and a changed count read as an
        // addition that dedupe then dropped in favour of local.
        // Events are keyed by their identity tuple; a remote change
        // applies only where the local side left the event untouched.
        fun keyOf(e: WatchEvent) = listOf(e.itemId, e.season, e.episode, e.watchedAt)
        val baseByKey = base.groupBy { keyOf(it) }
        val localByKey = local.groupBy { keyOf(it) }
        val remoteByKey = remote.groupBy { keyOf(it) }
        var result = local
        for ((key, baseEvents) in baseByKey) {
            val localEvents = localByKey[key].orEmpty()
            if (localEvents != baseEvents) continue // local touched it: local wins
            val remoteEvents = remoteByKey[key].orEmpty()
            if (remoteEvents == baseEvents) continue
            result = result.filter { keyOf(it) != key } + remoteEvents
        }
        val baseCounts = base.groupingBy { it }.eachCount().toMutableMap()
        val remoteAdditions = ArrayList<WatchEvent>()
        for (event in remote) {
            if (keyOf(event) in baseByKey) continue // handled above
            val remaining = baseCounts[event] ?: 0
            if (remaining > 0) baseCounts[event] = remaining - 1
            else remoteAdditions.add(event)
        }
        if (remoteAdditions.isEmpty() && result == local) return local
        return WatchHistoryRules.trim(result + remoteAdditions)
    }
}
