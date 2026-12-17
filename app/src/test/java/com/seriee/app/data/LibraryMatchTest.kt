package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Discover's "In library" tap resolving back to the library entry. */
class LibraryMatchTest {

    private fun item(
        id: String,
        source: String = "AniList",
        sourceId: String = "7",
        type: MediaType = MediaType.Series,
    ) = MediaItem(
        id = id,
        title = "Title $id",
        type = type,
        status = WatchStatus.Watching,
        poster = "",
        source = source,
        sourceId = sourceId,
    )

    private fun result(
        source: String = "AniList",
        sourceId: String = "7",
        type: MediaType = MediaType.Series,
    ) = MetadataResult(
        source = source,
        sourceId = sourceId,
        title = "Result",
        posterUrl = "",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = emptyList(),
        streamCandidates = emptyList(),
        type = type,
    )

    @Test
    fun `matches on source type and source id`() {
        val items = listOf(item("a"), item("b", sourceId = "8"))
        assertEquals("a", findLibraryItem(items, result())?.id)
    }

    @Test
    fun `type distinguishes a movie from a series with the same id`() {
        val items = listOf(item("movie", type = MediaType.Movie))
        assertNull(findLibraryItem(items, result(type = MediaType.Series)))
        assertEquals("movie", findLibraryItem(items, result(type = MediaType.Movie))?.id)
    }

    @Test
    fun `no match and blank source id return null`() {
        assertNull(findLibraryItem(emptyList(), result()))
        assertNull(findLibraryItem(listOf(item("a")), result(source = "TMDB")))
        assertNull(findLibraryItem(listOf(item("a")), result(sourceId = "")))
    }
}
