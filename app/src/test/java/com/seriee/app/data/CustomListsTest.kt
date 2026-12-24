package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Easy share-list editor logic: create/edit/duplicate/order. */
class CustomListsTest {

    private fun item(id: String, lists: List<String> = emptyList()) = MediaItem(
        id = id,
        title = "Title $id",
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
        lists = lists,
        updatedAt = 1L,
    )

    @Test
    fun `save creates a list in picker order without detail editing`() {
        val items = listOf(item("1"), item("2"), item("3"))
        val next = CustomLists.save(items, "Favourites", listOf("3", "1"), nowMs = 9L)
        assertEquals(
            listOf("3", "1"),
            CustomLists.members("Favourites", next).map { it.id }
        )
        assertEquals(emptyList<String>(), next[1].lists)
    }

    @Test
    fun `save edits membership and order, rename drops the old name`() {
        val items = CustomLists.save(
            listOf(item("1"), item("2"), item("3")),
            "Old", listOf("1", "2"), nowMs = 1L
        )
        val next = CustomLists.save(items, "New", listOf("2", "3"), "Old", nowMs = 2L)
        assertEquals(emptyList<String>(), CustomLists.members("Old", next).map { it.id })
        assertEquals(listOf("2", "3"), CustomLists.members("New", next).map { it.id })
        assertEquals(emptyList<String>(), next[0].lists)
    }

    @Test
    fun `members without positions keep library order after positioned`() {
        val items = listOf(
            item("1", listOf("Faves")),
            item("2", listOf("Faves")).copy(listPositions = mapOf("faves" to 0)),
            item("3", listOf("faves")),
        )
        assertEquals(
            listOf("2", "1", "3"),
            CustomLists.members("Faves", items).map { it.id }
        )
    }

    @Test
    fun `copyName terminates for a taken max-length name`() {
        // Base already at the 80-char cap and taken: appending " 2"
        // truncated back to the same candidate forever before the fix.
        val base = "a".repeat(74) + " copy"
        val items = listOf(item("1", listOf(base)))
        val name = CustomLists.copyName(items, "a".repeat(74), "copy")
        assertEquals(80, name.length)
        assertEquals(false, name.equals(base, ignoreCase = true))
    }

    @Test
    fun `duplicate copies members and order under a free name`() {
        val items = CustomLists.save(
            listOf(item("1"), item("2")), "Faves", listOf("2", "1"), nowMs = 1L
        )
        val copyName = CustomLists.copyName(items, "Faves", "copy")
        assertEquals("Faves copy", copyName)
        val next = CustomLists.duplicate(items, "Faves", copyName, nowMs = 2L)
        assertEquals(
            listOf("2", "1"),
            CustomLists.members("Faves copy", next).map { it.id }
        )
        // Taken target / missing source are no-ops.
        assertSame(next, CustomLists.duplicate(next, "Faves", "Faves copy"))
        assertSame(next, CustomLists.duplicate(next, "Nope", "Other"))
        assertEquals(
            "Faves copy 2",
            CustomLists.copyName(next, "Faves", "copy")
        )
    }

    @Test
    fun `blank name save is a no-op`() {
        val items = listOf(item("1"))
        assertSame(items, CustomLists.save(items, "  ", listOf("1")))
    }
}
