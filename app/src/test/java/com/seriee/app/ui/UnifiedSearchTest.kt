package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #601: unified search merge (library on top) and type chips. */
class UnifiedSearchTest {

    private fun item(
        id: String,
        title: String,
        type: MediaType = MediaType.Series,
        source: String = "",
        sourceId: String = "",
        altTitles: List<String> = emptyList()
    ) = MediaItem(
        id = id, title = title, type = type,
        status = WatchStatus.Watching, poster = "",
        source = source, sourceId = sourceId, altTitles = altTitles
    )

    private fun result(
        title: String,
        source: String = "TVMaze",
        sourceId: String = title,
        type: MediaType = MediaType.Series,
        year: String = "2026"
    ) = MetadataResult(
        source = source, sourceId = sourceId, title = title,
        posterUrl = "", description = "", tags = emptyList(),
        seasonEpisodeCounts = listOf(12), streamCandidates = emptyList(),
        year = year, type = type
    )

    @Test
    fun blankQueryMatchesNothing() {
        val merged = mergeUnifiedSearch(
            "  ", listOf(item("1", "Moon Harbor")),
            listOf(result("Moon Harbor")), UnifiedSearchType.All
        )
        assertTrue(merged.library.isEmpty())
        assertTrue(merged.external.isEmpty())
    }

    @Test
    fun libraryMatchesTitleAndAltTitlesCaseInsensitively() {
        val library = listOf(
            item("1", "Moon Harbor"),
            item("2", "Paper Moon Cafe", altTitles = listOf("Harbor Lights")),
            item("3", "Clockwork Garden")
        )
        val merged = mergeUnifiedSearch(
            "HARBOR", library, emptyList(), UnifiedSearchType.All
        )
        assertEquals(listOf("1", "2"), merged.library.map { it.id })
    }

    @Test
    fun libraryExactAndPrefixMatchesComeFirst() {
        val library = listOf(
            item("1", "The Moon Harbor Club"),
            item("2", "Moon Harbor Nights"),
            item("3", "Moon Harbor")
        )
        val merged = mergeUnifiedSearch(
            "moon harbor", library, emptyList(), UnifiedSearchType.All
        )
        assertEquals(listOf("3", "2", "1"), merged.library.map { it.id })
    }

    @Test
    fun externalAlreadyInLibraryIsDropped() {
        val library = listOf(
            item("1", "Moon Harbor", source = "AniList", sourceId = "42")
        )
        val external = listOf(
            result("Moon Harbor", source = "AniList", sourceId = "42"),
            result("Moon Harbor Returns", source = "AniList", sourceId = "43")
        )
        val merged = mergeUnifiedSearch(
            "moon harbor", library, external, UnifiedSearchType.All
        )
        assertEquals(listOf("1"), merged.library.map { it.id })
        assertEquals(listOf("Moon Harbor Returns"), merged.external.map { it.title })
    }

    @Test
    fun duplicateExternalRowsCollapse() {
        val external = listOf(
            result("Clockwork Garden", source = "TMDB", sourceId = "7"),
            result("Clockwork Garden", source = "TMDB", sourceId = "7"),
            result("Clockwork Garden", source = "TVMaze", sourceId = "9")
        )
        val merged = mergeUnifiedSearch(
            "clockwork", emptyList(), external, UnifiedSearchType.All
        )
        assertEquals(2, merged.external.size)
    }

    @Test
    fun typeChipsClassifyAnimeByAniListSource() {
        assertEquals(
            UnifiedSearchType.Anime,
            unifiedSearchTypeOf("AniList", MediaType.Series)
        )
        // An AniList movie is Anime, not Movie: chips stay exclusive.
        assertEquals(
            UnifiedSearchType.Anime,
            unifiedSearchTypeOf("anilist", MediaType.Movie)
        )
        assertEquals(
            UnifiedSearchType.Movie,
            unifiedSearchTypeOf("TMDB", MediaType.Movie)
        )
        assertEquals(
            UnifiedSearchType.Series,
            unifiedSearchTypeOf("", MediaType.Series)
        )
    }

    @Test
    fun typeChipFiltersBothSections() {
        val library = listOf(
            item("1", "Moon Harbor", source = "AniList", sourceId = "1"),
            item("2", "Moon Harbor Film", type = MediaType.Movie, source = "TMDB"),
            item("3", "Moon Harbor Show", source = "TVMaze")
        )
        val external = listOf(
            result("Moon Harbor Anime", source = "AniList", sourceId = "2"),
            result("Moon Harbor Movie", source = "TMDB", type = MediaType.Movie),
            result("Moon Harbor Series", source = "TVMaze")
        )

        val anime = mergeUnifiedSearch("moon", library, external, UnifiedSearchType.Anime)
        assertEquals(listOf("1"), anime.library.map { it.id })
        assertEquals(listOf("Moon Harbor Anime"), anime.external.map { it.title })

        val movie = mergeUnifiedSearch("moon", library, external, UnifiedSearchType.Movie)
        assertEquals(listOf("2"), movie.library.map { it.id })
        assertEquals(listOf("Moon Harbor Movie"), movie.external.map { it.title })

        val series = mergeUnifiedSearch("moon", library, external, UnifiedSearchType.Series)
        assertEquals(listOf("3"), series.library.map { it.id })
        assertEquals(listOf("Moon Harbor Series"), series.external.map { it.title })
    }
}
