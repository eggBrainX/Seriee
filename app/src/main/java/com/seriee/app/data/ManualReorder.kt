package com.seriee.app.data

/**
 * Manual drag reorder (issue #440), pure logic.
 *
 * The stored library order is the list order (Room `position`), so a
 * reorder is just a new list handed to the normal commit path, which
 * already writes position-only updates for rows whose payload did not
 * change. Dragging happens inside a possibly filtered view, so the
 * visible subset is reordered in place: slots occupied by visible
 * titles are refilled in the new visible order and hidden titles keep
 * their exact slots.
 */
internal fun applyVisibleOrder(
    all: List<MediaItem>,
    visibleOrderedIds: List<String>
): List<MediaItem> {
    if (visibleOrderedIds.size < 2) return all
    val byId = all.associateBy { it.id }
    val visible = visibleOrderedIds.distinct().filter { it in byId }
    if (visible.size < 2) return all
    val visibleSet = visible.toSet()
    val queue = ArrayDeque(visible.map { byId.getValue(it) })
    return all.map { item -> if (item.id in visibleSet) queue.removeFirst() else item }
}

/** [ids] with the entry at [fromIndex] moved to [toIndex]; no-op out of range. */
internal fun movedOrder(ids: List<String>, fromIndex: Int, toIndex: Int): List<String> {
    if (fromIndex !in ids.indices || toIndex !in ids.indices || fromIndex == toIndex) return ids
    val out = ids.toMutableList()
    out.add(toIndex, out.removeAt(fromIndex))
    return out
}
