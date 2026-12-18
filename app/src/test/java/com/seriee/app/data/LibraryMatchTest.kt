package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Cross-source "already in library" matching (#516). */
class LibraryMatchTest {

    private fun item(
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
            LocalDate.of(it, 4, 1).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli()
        },
        altTitles = altTitles,
    )

    private fun result(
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
        val items = listOf(item("a", "Frieren"))
        assertEquals(
            "a",
            findLibraryItem(items, result("Other", source = "TMDB", sourceId = "123"))?.id
        )
    }

    @Test
    fun sameTitleFromAnotherSourceMatches() {
        val items = listOf(item("a", "Frieren: Beyond Journey's End"))
        val found = findLibraryItem(items, result("Frieren - Beyond Journey's End"))
        assertEquals("a", found?.id)
        assertTrue(LibraryMatchIndex(items).contains(result("Frieren: Beyond Journey's End")))
    }

    @Test
    fun altTitleMatches() {
        val items = listOf(item("a", "Sousou no Frieren", altTitles = listOf("Frieren")))
        assertEquals("a", findLibraryItem(items, result("Frieren"))?.id)
    }

    @Test
    fun remakeWithDifferentYearDoesNotMatch() {
        val items = listOf(item("a", "Frieren", year = 2023))
        assertNull(findLibraryItem(items, result("Frieren", year = "2024")))
        assertFalse(LibraryMatchIndex(items).contains(result("Frieren", year = "2024")))
    }

    @Test
    fun unknownYearStillMatchesAndTypeMustAgree() {
        val items = listOf(item("a", "Frieren", year = null))
        assertEquals("a", findLibraryItem(items, result("Frieren", year = ""))?.id)
        assertNull(
            findLibraryItem(items, result("Frieren", type = MediaType.Movie, year = ""))
        )
    }

    @Test
    fun normalizeTitleKeyStripsPunctuationAndCase() {
        assertEquals("frieren beyond journey s end", normalizeTitleKey(" Frieren:  Beyond Journey's End! "))
        assertEquals("", normalizeTitleKey("!!!"))
    }
}
