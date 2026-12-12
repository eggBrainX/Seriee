package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Regression tests for go-to-episode in the add/edit sheet (issue #367):
 * totals may exceed 9999 (the field now takes 6 digits), and in
 * missing-only mode a filled episode has no page to jump to — the caller
 * shows feedback instead of silently clearing the field.
 */
class EpisodeGoToPageTest {

    @Test
    fun `plain mode pages by position and clamps to the total`() {
        assertEquals(0, episodeGoToPage(1, total = 120, missingOnly = false, missingEpisodes = emptyList(), pageSize = 50))
        assertEquals(1, episodeGoToPage(51, total = 120, missingOnly = false, missingEpisodes = emptyList(), pageSize = 50))
        assertEquals(2, episodeGoToPage(999_999, total = 120, missingOnly = false, missingEpisodes = emptyList(), pageSize = 50))
        assertEquals(0, episodeGoToPage(0, total = 120, missingOnly = false, missingEpisodes = emptyList(), pageSize = 50))
    }

    @Test
    fun `episodes beyond 9999 are reachable`() {
        assertEquals(
            240,
            episodeGoToPage(12_345, total = 20_000, missingOnly = false, missingEpisodes = emptyList(), pageSize = 50)
        )
    }

    @Test
    fun `missing-only mode pages within the missing list`() {
        val missing = (1..200).filter { it % 2 == 0 }
        assertEquals(0, episodeGoToPage(2, total = 200, missingOnly = true, missingEpisodes = missing, pageSize = 50))
        assertEquals(1, episodeGoToPage(102, total = 200, missingOnly = true, missingEpisodes = missing, pageSize = 50))
    }

    @Test
    fun `missing-only mode returns null for a filled episode`() {
        val missing = listOf(2, 4, 6)
        assertNull(episodeGoToPage(3, total = 6, missingOnly = true, missingEpisodes = missing, pageSize = 50))
        assertNull(episodeGoToPage(6, total = 0, missingOnly = false, missingEpisodes = emptyList(), pageSize = 50))
    }
}
