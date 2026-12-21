package com.seriee.app.ui

import com.seriee.app.data.LibraryViewMode
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryViewModeTest {

    @Test
    fun cycleOrderWrapsThroughAllSixModes() {
        val order = generateSequence(LibraryViewMode.Grid3) { it.next() }
            .take(7)
            .toList()
        assertEquals(
            listOf(
                LibraryViewMode.Grid3,
                LibraryViewMode.Grid2,
                LibraryViewMode.List,
                LibraryViewMode.Compact,
                LibraryViewMode.Banner,
                LibraryViewMode.Shelf,
                LibraryViewMode.Grid3
            ),
            order
        )
    }

    @Test
    fun onlyGridModesAreGrid() {
        assertTrue(LibraryViewMode.Grid3.isGrid)
        assertTrue(LibraryViewMode.Grid2.isGrid)
        assertFalse(LibraryViewMode.List.isGrid)
        assertFalse(LibraryViewMode.Compact.isGrid)
        assertFalse(LibraryViewMode.Banner.isGrid)
        assertFalse(LibraryViewMode.Shelf.isGrid)
    }

    @Test
    fun storedNameWinsOverLegacyPreference() {
        // Persistence round-trip: the enum name is what is stored.
        LibraryViewMode.entries.forEach { mode ->
            assertEquals(mode, LibraryViewMode.resolve(mode.name, legacyGridView = true))
            assertEquals(mode, LibraryViewMode.resolve(mode.name, legacyGridView = false))
        }
    }

    @Test
    fun legacyGridListPreferenceMapsWhenNothingStored() {
        // Upgrade path: old adaptive grid -> Grid 3, old list -> List.
        assertEquals(LibraryViewMode.Grid3, LibraryViewMode.resolve(null, legacyGridView = true))
        assertEquals(LibraryViewMode.List, LibraryViewMode.resolve(null, legacyGridView = false))
        assertEquals(LibraryViewMode.Grid3, LibraryViewMode.resolve("", legacyGridView = true))
    }

    @Test
    fun unknownStoredNameFallsBackToLegacyPreference() {
        assertEquals(
            LibraryViewMode.List,
            LibraryViewMode.resolve("NoSuchMode", legacyGridView = false)
        )
        assertEquals(
            LibraryViewMode.Grid3,
            LibraryViewMode.resolve("grid3", legacyGridView = true)
        )
    }

    @Test
    fun shelfGroupsByStatusInStatusOrderPreservingItemOrder() {
        val items = listOf(
            "a" to WatchStatus.Completed,
            "b" to WatchStatus.Watching,
            "c" to WatchStatus.Completed,
            "d" to WatchStatus.PlanToWatch,
            "e" to WatchStatus.Watching
        )
        val groups = shelfGroups(items) { it.second }
        assertEquals(
            listOf(WatchStatus.Watching, WatchStatus.Completed, WatchStatus.PlanToWatch),
            groups.map { it.first }
        )
        assertEquals(listOf("b", "e"), groups[0].second.map { it.first })
        assertEquals(listOf("a", "c"), groups[1].second.map { it.first })
        assertEquals(listOf("d"), groups[2].second.map { it.first })
    }

    @Test
    fun shelfGroupsOmitsEmptyStatuses() {
        assertEquals(
            emptyList<Pair<WatchStatus, List<String>>>(),
            shelfGroups(emptyList<String>()) { WatchStatus.Watching }
        )
        val groups = shelfGroups(listOf("x")) { WatchStatus.Dropped }
        assertEquals(listOf(WatchStatus.Dropped), groups.map { it.first })
    }
}
