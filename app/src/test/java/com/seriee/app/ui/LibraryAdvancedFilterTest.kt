package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * Collection header, type chips, full filter sheet logic and source
 * badges: the pure halves of the Library header/filter/badge work.
 */
class LibraryAdvancedFilterTest {

    private fun item(
        id: String,
        type: MediaType = MediaType.Series,
        status: WatchStatus = WatchStatus.Watching,
        source: String = "",
        tags: List<String> = emptyList(),
        rating: Int = 0,
        totalEp: Int = 12,
        updatedAt: Long = 0L,
        releaseYear: Int? = null,
        airing: Boolean = false,
        airingStarted: Boolean = false
    ) = MediaItem(
        id = id,
        title = id,
        type = type,
        status = status,
        poster = "",
        source = source,
        tags = tags,
        rating = rating,
        totalEp = totalEp,
        updatedAt = updatedAt,
        releaseDate = releaseYear?.let {
            Calendar.getInstance().apply {
                set(it, Calendar.JUNE, 15, 12, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        },
        airing = airing,
        airingStarted = airingStarted
    )

    private fun ids(
        list: List<MediaItem>,
        typeFilter: Int = 0,
        statusSet: Set<WatchStatus> = emptySet(),
        genreSet: Set<String> = emptySet(),
        epMin: Float = 0f,
        epMax: Float = 0f,
        sortBy: LibrarySort = LibrarySort.TITLE
    ) = filterLibraryItems(
        list, "", typeFilter, LibraryFilter.All, null, null, sortBy,
        0f, 5f, 0f, 0f,
        statusSet = statusSet, genreSet = genreSet, epMin = epMin, epMax = epMax
    ).map { it.id }

    @Test
    fun `header counts total and airing now`() {
        val list = listOf(
            item("a", airing = true, airingStarted = true),
            item("b", airing = true, airingStarted = false),
            item("c")
        )
        assertEquals(3 to 1, libraryHeaderCounts(list))
        assertEquals(0 to 0, libraryHeaderCounts(emptyList()))
    }

    @Test
    fun `type chips partition anime movie series`() {
        val list = listOf(
            item("anime-series", source = "AniList"),
            item("anime-movie", type = MediaType.Movie, source = "myanimelist"),
            item("tagged", tags = listOf(" Anime ")),
            item("series", source = "TVMaze"),
            item("movie", type = MediaType.Movie, source = "TMDB"),
            item("manual")
        )
        assertEquals(
            listOf("anime-movie", "anime-series", "tagged"),
            ids(list, typeFilter = 3)
        )
        assertEquals(listOf("manual", "series"), ids(list, typeFilter = 1))
        assertEquals(listOf("movie"), ids(list, typeFilter = 2))
        assertEquals(6, ids(list, typeFilter = 0).size)
    }

    @Test
    fun `status multi-select matches any selected status`() {
        val list = listOf(
            item("watching", status = WatchStatus.Watching),
            item("done", status = WatchStatus.Completed),
            item("dropped", status = WatchStatus.Dropped)
        )
        assertEquals(
            listOf("done", "watching"),
            ids(list, statusSet = setOf(WatchStatus.Watching, WatchStatus.Completed))
        )
        assertEquals(3, ids(list).size)
    }

    @Test
    fun `genre multi-select matches any genre case-insensitively`() {
        val list = listOf(
            item("a", tags = listOf("Drama", "Romance")),
            item("b", tags = listOf(" action ")),
            item("c", tags = listOf("Comedy")),
            item("d")
        )
        assertEquals(
            listOf("a", "b"),
            ids(list, genreSet = setOf("drama", "Action"))
        )
    }

    @Test
    fun `episode range bounds are inclusive and zero is unbounded`() {
        val list = listOf(
            item("short", totalEp = 6),
            item("mid", totalEp = 12),
            item("long", totalEp = 100),
            item("film", type = MediaType.Movie, totalEp = 1)
        )
        assertEquals(listOf("mid", "short"), ids(list, epMin = 6f, epMax = 12f))
        assertEquals(listOf("long"), ids(list, epMin = 50f))
        assertEquals(listOf("film", "short"), ids(list, epMax = 6f))
        assertEquals(4, ids(list).size)
    }

    @Test
    fun `sort by year newest first undated last`() {
        val list = listOf(
            item("old", releaseYear = 2001),
            item("undated"),
            item("new", releaseYear = 2026)
        )
        assertEquals(
            listOf("new", "old", "undated"),
            ids(list, sortBy = LibrarySort.YEAR)
        )
    }

    @Test
    fun `sort by episode count descending`() {
        val list = listOf(
            item("few", totalEp = 6),
            item("many", totalEp = 100),
            item("some", totalEp = 24)
        )
        assertEquals(
            listOf("many", "some", "few"),
            ids(list, sortBy = LibrarySort.EPISODES)
        )
    }

    @Test
    fun `active filter count counts groups once`() {
        assertEquals(
            0,
            libraryActiveFilterCount(
                "", 0, LibraryFilter.All, emptySet(), null, emptySet(),
                null, 0f, 5f, 0f, 0f, 0f, 0f
            )
        )
        assertEquals(
            6,
            libraryActiveFilterCount(
                "moon", 3, LibraryFilter.All,
                setOf(WatchStatus.Watching, WatchStatus.Completed),
                null, setOf("Drama", "Action"),
                null, 3f, 5f, 2020f, 2026f, 1f, 24f
            )
        )
        // Single-select and multi-select of one group still count once.
        assertEquals(
            2,
            libraryActiveFilterCount(
                "", 0, LibraryFilter.Watching, setOf(WatchStatus.Completed),
                "Drama", setOf("Action"),
                null, 0f, 5f, 0f, 0f, 0f, 0f
            )
        )
    }

    @Test
    fun `source badge labels canonicalise known sources`() {
        assertEquals("AniList", sourceBadgeLabel("anilist"))
        assertEquals("TMDB", sourceBadgeLabel(" TMDB "))
        assertEquals("TVMaze", sourceBadgeLabel("tvmaze"))
        assertEquals("OMDb", sourceBadgeLabel("omdb"))
        assertEquals("MyDramaList", sourceBadgeLabel("mydramalist"))
        assertEquals("Manual", sourceBadgeLabel(""))
        assertEquals("Manual", sourceBadgeLabel("   "))
        assertEquals("Trakt", sourceBadgeLabel("trakt"))
        assertEquals("Some Import", sourceBadgeLabel("Some Import"))
        assertEquals(16, sourceBadgeLabel("x".repeat(40)).length)
    }
}
