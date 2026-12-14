package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Three-way merge behind the widget ↔ ViewModel lost-update fix (#169):
 * base = the snapshot the local edit started from, local = the ViewModel's
 * edited list, remote = the newest stored list (widget change included).
 */
class LibraryMergeTest {

    private fun item(id: String, ep: Int, pinned: Boolean = false) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = ep, totalEp = 20,
        pinned = pinned, updatedAt = 1_000L,
    )

    private fun event(itemId: String, episode: Int, watchedAt: Long) =
        WatchEvent(itemId, "T$itemId", MediaType.Series, 1, episode, 1, watchedAt)

    @Test
    fun `widget increment survives a ViewModel edit to another item`() {
        val base = listOf(item("1", 3), item("2", 5))
        val local = listOf(item("1", 3), item("2", 5, pinned = true))
        val remote = listOf(item("1", 4), item("2", 5)) // widget +1 on item 1
        val merged = LibraryMerge.mergeItems(base, local, remote)
        assertEquals(4, merged.first { it.id == "1" }.currentEp)
        assertTrue(merged.first { it.id == "2" }.pinned)
    }

    @Test
    fun `local edit to the same item wins over concurrent remote change`() {
        val base = listOf(item("1", 3))
        val local = listOf(item("1", 3, pinned = true))
        val remote = listOf(item("1", 4))
        val merged = LibraryMerge.mergeItems(base, local, remote)
        assertEquals(local, merged)
    }

    @Test
    fun `external addition is kept and local deletion stays deleted`() {
        val base = listOf(item("1", 3), item("2", 5))
        val local = listOf(item("1", 3)) // item 2 deleted locally
        val remote = listOf(item("1", 3), item("2", 6), item("3", 1))
        val merged = LibraryMerge.mergeItems(base, local, remote)
        assertEquals(listOf("1", "3"), merged.map { it.id })
    }

    @Test
    fun `remote deletion of an untouched item is honoured`() {
        val base = listOf(item("1", 3), item("2", 5))
        val local = listOf(item("1", 3, pinned = true), item("2", 5))
        val remote = listOf(item("1", 3)) // item 2 deleted remotely
        val merged = LibraryMerge.mergeItems(base, local, remote)
        assertEquals(listOf("1"), merged.map { it.id })
        assertTrue(merged.single().pinned)
    }

    @Test
    fun `no external change returns the local list`() {
        val base = listOf(item("1", 3))
        val local = listOf(item("1", 4), item("2", 0))
        assertEquals(local, LibraryMerge.mergeItems(base, local, base))
    }

    @Test
    fun `widget history event survives a local append`() {
        val now = System.currentTimeMillis()
        val base = listOf(event("1", 3, now - 2_000))
        val local = listOf(event("2", 1, now), event("1", 3, now - 2_000))
        val remote = listOf(event("1", 4, now - 1_000), event("1", 3, now - 2_000))
        val merged = LibraryMerge.mergeHistory(base, local, remote)
        assertEquals(3, merged.size)
        assertTrue(merged.any { it.itemId == "1" && it.episode == 4 })
        assertTrue(merged.any { it.itemId == "2" && it.episode == 1 })
    }

    @Test
    fun `local history removal stays removed while external append is kept`() {
        val now = System.currentTimeMillis()
        val base = listOf(event("1", 3, now - 2_000), event("1", 2, now - 3_000))
        val local = listOf(event("1", 2, now - 3_000)) // episode 3 unlogged
        val remote = listOf(event("2", 1, now - 1_000)) + base
        val merged = LibraryMerge.mergeHistory(base, local, remote)
        assertEquals(2, merged.size)
        assertTrue(merged.none { it.itemId == "1" && it.episode == 3 })
        assertTrue(merged.any { it.itemId == "2" })
    }

    @Test
    fun `remote reorder survives when local did not reorder`() {
        val base = listOf(item("1", 3), item("2", 5), item("3", 1))
        val local = listOf(item("1", 3), item("2", 5, pinned = true), item("3", 1))
        val remote = listOf(item("3", 1), item("1", 3), item("2", 5))
        val merged = LibraryMerge.mergeItems(base, local, remote)
        assertEquals(listOf("3", "1", "2"), merged.map { it.id })
        assertTrue(merged.first { it.id == "2" }.pinned)
    }

    @Test
    fun `local reorder wins over remote reorder`() {
        val base = listOf(item("1", 3), item("2", 5))
        val local = listOf(item("2", 5), item("1", 3))
        val remote = listOf(item("1", 4), item("2", 5))
        val merged = LibraryMerge.mergeItems(base, local, remote)
        assertEquals(listOf("2", "1"), merged.map { it.id })
    }

    @Test
    fun `remote history count edit and removal are kept`() {
        val now = System.currentTimeMillis()
        val baseEvent = event("1", 3, now - 2_000).copy(count = 5)
        val other = event("1", 2, now - 3_000)
        val base = listOf(baseEvent, other)
        val local = base
        val remote = listOf(baseEvent.copy(count = 2)) // other removed remotely
        val merged = LibraryMerge.mergeHistory(base, local, remote)
        assertEquals(1, merged.size)
        assertEquals(2, merged.single().count)
    }

}
