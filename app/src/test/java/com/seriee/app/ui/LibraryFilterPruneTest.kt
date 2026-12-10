package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Unit tests for pruning stale Library tag/list filter selections (#162). */
class LibraryFilterPruneTest {

    @Test
    fun noSelectionStaysNull() {
        assertNull(prunedNameFilter(null, listOf("Action", "Drama")))
        assertNull(prunedNameFilter(null, emptyList()))
    }

    @Test
    fun selectionStillPresentIsKept() {
        assertEquals("Action", prunedNameFilter("Action", listOf("Action", "Drama")))
    }

    @Test
    fun selectionMatchesCaseInsensitively() {
        // The filter predicate matches tags/lists case-insensitively, so a
        // differently-cased survivor must keep the selection alive.
        assertEquals("action", prunedNameFilter("action", listOf("Action")))
    }

    @Test
    fun vanishedSelectionIsPruned() {
        assertNull(prunedNameFilter("Watch Later", listOf("Favourites")))
        assertNull(prunedNameFilter("Watch Later", emptyList()))
    }
}
