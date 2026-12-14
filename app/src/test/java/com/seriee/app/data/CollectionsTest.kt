package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionsTest {

    private fun item(
        id: String,
        title: String,
        collection: String = "",
        currentEp: Int = 0,
        totalEp: Int = 12
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
        collection = collection
    )

    @Test
    fun baseTitleStripsSeasonPartAndMovieSuffixes() {
        assertEquals("frieren", franchiseBaseTitle("Frieren Season 2"))
        assertEquals("frieren", franchiseBaseTitle("Frieren: Part 2"))
        assertEquals("frieren", franchiseBaseTitle("Frieren the Movie"))
        assertEquals("show", franchiseBaseTitle("Show Season 2 Part 2"))
        assertEquals("show", franchiseBaseTitle("Show 2nd Season"))
        assertEquals("show", franchiseBaseTitle("Show (2024)"))
        assertEquals("86", franchiseBaseTitle("86"))
    }

    @Test
    fun numericAndGenericTitlesDoNotFalseGroup() {
        // "9-1-1" must not reduce to "9" (hyphen is not a separator here).
        assertEquals("9-1-1", franchiseBaseTitle("9-1-1"))
        val entries = groupIntoCollections(
            listOf(
                item("1", "9-1-1"),
                item("2", "9"),
                item("3", "The Movie"),
                item("4", "The Special"),
                item("5", ""),
                item("6", ""),
            )
        )
        assertEquals(6, entries.size)
        assertTrue(entries.all { it is LibraryEntry.Single })
    }

    @Test
    fun franchiseSiblingsGroupAndSinglesStay() {
        val entries = groupIntoCollections(
            listOf(
                item("1", "Frieren", currentEp = 12),
                item("2", "Solo Title"),
                item("3", "Frieren Season 2", currentEp = 3),
                item("4", "Frieren the Movie", currentEp = 1, totalEp = 1)
            )
        )
        assertEquals(2, entries.size)
        val group = (entries[0] as LibraryEntry.Group).collection
        assertEquals("Frieren", group.name)
        assertEquals(listOf("1", "3", "4"), group.items.map { it.id })
        assertEquals(16, group.watchedEpisodes)
        assertEquals(25, group.totalEpisodes)
        assertEquals(64, group.percent)
        assertTrue(entries[1] is LibraryEntry.Single)
    }

    @Test
    fun manualAssignmentWinsAndSingleManualStaysPlain() {
        val entries = groupIntoCollections(
            listOf(
                item("1", "Alpha", collection = "My Franchise"),
                item("2", "Beta", collection = "my franchise"),
                item("3", "Gamma", collection = "Alone")
            )
        )
        val group = (entries[0] as LibraryEntry.Group).collection
        assertTrue(group.manual)
        assertEquals("My Franchise", group.name)
        assertEquals(2, group.items.size)
        assertTrue(entries[1] is LibraryEntry.Single)
    }

    @Test
    fun manualTitleDoesNotJoinHeuristicGroup() {
        val entries = groupIntoCollections(
            listOf(
                item("1", "Frieren"),
                item("2", "Frieren Season 2", collection = "Elsewhere"),
                item("3", "Frieren Part 2")
            )
        )
        // 1+3 group automatically; 2 is a lone manual single.
        assertEquals(2, entries.size)
        assertEquals(
            listOf("1", "3"),
            (entries[0] as LibraryEntry.Group).collection.items.map { it.id }
        )
        assertTrue(entries[1] is LibraryEntry.Single)
    }

    @Test
    fun emptyAndAllSingleLibrariesPassThrough() {
        assertTrue(groupIntoCollections(emptyList()).isEmpty())
        val entries = groupIntoCollections(listOf(item("1", "A"), item("2", "B")))
        assertTrue(entries.all { it is LibraryEntry.Single })
    }

    @Test
    fun movedCollectionOrderTravelsAsOneBlock() {
        // Issue #462: a collection moves among entries as one block.
        val entries = groupIntoCollections(
            listOf(
                item("1", "Alpha"),
                item("2", "Frieren"),
                item("3", "Frieren Season 2"),
                item("4", "Beta"),
            )
        )
        val key = (entries[1] as LibraryEntry.Group).collection.key
        assertEquals(listOf("2", "3", "1", "4"), movedCollectionOrder(entries, key, -1))
        assertEquals(listOf("1", "4", "2", "3"), movedCollectionOrder(entries, key, 1))
        // Ends and unknown keys do not move.
        val first = groupIntoCollections(
            listOf(item("2", "Frieren"), item("3", "Frieren Season 2"), item("1", "Alpha"))
        )
        val firstKey = (first[0] as LibraryEntry.Group).collection.key
        assertNull(movedCollectionOrder(first, firstKey, -1))
        assertNull(movedCollectionOrder(entries, "auto:nope", 1))
        assertNull(movedCollectionOrder(entries, key, 0))
    }
}
