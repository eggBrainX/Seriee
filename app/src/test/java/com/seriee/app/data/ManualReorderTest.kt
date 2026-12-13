package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Manual drag reorder (#440): visible-subset order application. */
class ManualReorderTest {

    private fun item(id: String) = MediaItem(
        id = id, title = id, type = MediaType.Series,
        status = WatchStatus.Watching, poster = ""
    )

    private fun ids(items: List<MediaItem>) = items.map { it.id }

    @Test
    fun `full reorder applies exactly`() {
        val all = listOf(item("a"), item("b"), item("c"))
        assertEquals(listOf("c", "a", "b"), ids(applyVisibleOrder(all, listOf("c", "a", "b"))))
    }

    @Test
    fun `filtered reorder keeps hidden titles in their slots`() {
        val all = listOf(item("a"), item("x"), item("b"), item("y"), item("c"))
        // Only a/b/c visible (search/filter), dragged to c, a, b.
        assertEquals(
            listOf("c", "x", "a", "y", "b"),
            ids(applyVisibleOrder(all, listOf("c", "a", "b")))
        )
    }

    @Test
    fun `unknown and duplicate ids are ignored`() {
        val all = listOf(item("a"), item("b"))
        assertEquals(listOf("b", "a"), ids(applyVisibleOrder(all, listOf("b", "ghost", "b", "a"))))
    }

    @Test
    fun `single or empty visible order is a no-op`() {
        val all = listOf(item("a"), item("b"))
        assertEquals(all, applyVisibleOrder(all, listOf("b")))
        assertEquals(all, applyVisibleOrder(all, emptyList()))
    }

    @Test
    fun `movedOrder moves and clamps`() {
        assertEquals(listOf("b", "c", "a"), movedOrder(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), movedOrder(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), movedOrder(listOf("a", "b"), 0, 5))
        assertEquals(listOf("a", "b"), movedOrder(listOf("a", "b"), -1, 1))
        assertEquals(listOf("a", "b"), movedOrder(listOf("a", "b"), 1, 1))
    }
}
