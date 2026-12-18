package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private fun titledItem(
        id: String,
        title: String,
        source: String = "TMDB",
        sourceId: String = "123",
        type: MediaType = MediaType.Series,
        year: Int? = 2024,
        altTitles: List<String> = emptyList(),
    ) = MediaItem(
        id = id,
        title = title,
        type = type,
        status = WatchStatus.Watching,
        poster = "",
        source = source,
        sourceId = sourceId,
        releaseDate = year?.let {
            java.time.LocalDate.of(it, 4, 1)
                .atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant().toEpochMilli()
        },
        altTitles = altTitles,
    )

    private fun titledResult(
        title: String,
        source: String = "AniList",
        sourceId: String = "999",
        type: MediaType = MediaType.Series,
        year: String = "2024",
        altTitles: List<String> = emptyList(),
    ) = MetadataResult(
        source = source,
        sourceId = sourceId,
        title = title,
        posterUrl = "",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = emptyList(),
        streamCandidates = emptyList(),
        year = year,
        type = type,
        altTitles = altTitles,
    )

    @Test
    fun exactMatchStillWins() {
        val items = listOf(titledItem("a", "Frieren"))
        assertEquals(
            "a",
            findLibraryItem(items, titledResult("Other", source = "TMDB", sourceId = "123"))?.id
        )
    }

    @Test
    fun sameTitleFromAnotherSourceMatches() {
        val items = listOf(titledItem("a", "Frieren: Beyond Journey's End"))
        val found = findLibraryItem(items, titledResult("Frieren - Beyond Journey's End"))
        assertEquals("a", found?.id)
        assertTrue(LibraryMatchIndex(items).contains(titledResult("Frieren: Beyond Journey's End")))
    }

    @Test
    fun altTitleMatches() {
        val items = listOf(titledItem("a", "Sousou no Frieren", altTitles = listOf("Frieren")))
        assertEquals("a", findLibraryItem(items, titledResult("Frieren"))?.id)
    }

    @Test
    fun remakeWithDifferentYearDoesNotMatch() {
        val items = listOf(titledItem("a", "Frieren", year = 2023))
        assertNull(findLibraryItem(items, titledResult("Frieren", year = "2024")))
        assertFalse(LibraryMatchIndex(items).contains(titledResult("Frieren", year = "2024")))
    }

    @Test
    fun unknownYearStillMatchesAndTypeMustAgree() {
        val items = listOf(titledItem("a", "Frieren", year = null))
        assertEquals("a", findLibraryItem(items, titledResult("Frieren", year = ""))?.id)
        assertNull(
            findLibraryItem(items, titledResult("Frieren", type = MediaType.Movie, year = ""))
        )
    }

    @Test
    fun normalizeTitleKeyStripsPunctuationAndCase() {
        assertEquals("frieren beyond journey s end", normalizeTitleKey(" Frieren:  Beyond Journey's End! "))
        assertEquals("", normalizeTitleKey("!!!"))
    }
}
