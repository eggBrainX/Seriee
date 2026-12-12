package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/** Unit tests for the extracted Library filter+sort pass. */
class LibraryFilterEngineTest {

    private fun item(
        id: String,
        title: String = id,
        type: MediaType = MediaType.Series,
        status: WatchStatus = WatchStatus.Watching,
        pinned: Boolean = false,
        rating: Int = 0,
        updatedAt: Long = 0L,
        tags: List<String> = emptyList(),
        lists: List<String> = emptyList(),
        releaseYear: Int? = null,
        currentEp: Int = 0,
        totalEp: Int = 10
    ) = MediaItem(
        id = id,
        title = title,
        type = type,
        status = status,
        poster = "",
        pinned = pinned,
        rating = rating,
        updatedAt = updatedAt,
        tags = tags,
        lists = lists,
        releaseDate = releaseYear?.let {
            Calendar.getInstance().apply {
                set(it, Calendar.JUNE, 15, 12, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        },
        currentEp = currentEp,
        totalEp = totalEp
    )

    private fun filter(
        list: List<MediaItem>,
        query: String = "",
        typeFilter: Int = 0,
        statusFilter: LibraryFilter = LibraryFilter.All,
        tagFilter: String? = null,
        listFilter: String? = null,
        sortBy: LibrarySort = LibrarySort.RECENT,
        ratingMin: Float = 0f,
        ratingMax: Float = 5f,
        yearMin: Float = 0f,
        yearMax: Float = 0f
    ) = filterLibraryItems(
        list, query, typeFilter, statusFilter, tagFilter, listFilter,
        sortBy, ratingMin, ratingMax, yearMin, yearMax
    ).map { it.id }

    @Test
    fun searchIsTrimmedAndCaseInsensitive() {
        val list = listOf(item("a", "Frieren"), item("b", "Berserk"))
        assertEquals(listOf("a"), filter(list, query = "  fri "))
        assertEquals(listOf("b", "a"), filter(list, query = "  ", sortBy = LibrarySort.TITLE))
    }

    @Test
    fun typeStatusTagAndListFiltersCombine() {
        val list = listOf(
            item("a", type = MediaType.Movie, status = WatchStatus.Completed, tags = listOf("Action"), lists = listOf("Faves")),
            item("b", type = MediaType.Movie, status = WatchStatus.Completed, tags = listOf("Drama"), lists = listOf("Faves")),
            item("c", type = MediaType.Series, status = WatchStatus.Completed, tags = listOf("action"), lists = listOf("Faves")),
            item("d", type = MediaType.Movie, status = WatchStatus.Watching, tags = listOf("Action"), lists = listOf("Other"))
        )
        assertEquals(
            listOf("a"),
            filter(
                list, typeFilter = 2, statusFilter = LibraryFilter.Completed,
                tagFilter = "ACTION", listFilter = "faves"
            )
        )
    }

    @Test
    fun ratingRangeCountsUnratedAsZero() {
        val list = listOf(item("a", rating = 0), item("b", rating = 3), item("c", rating = 5))
        assertEquals(listOf("b"), filter(list, ratingMin = 1f, ratingMax = 4f))
        assertEquals(3, filter(list).size)
    }

    @Test
    fun yearRangePassesUndatedTitlesAndHonoursSentinels() {
        val list = listOf(
            item("old", releaseYear = 1999),
            item("new", releaseYear = 2024),
            item("undated")
        )
        assertEquals(
            setOf("new", "undated"),
            filter(list, yearMin = 2020f).toSet()
        )
        assertEquals(
            setOf("old", "undated"),
            filter(list, yearMax = 2000f).toSet()
        )
        assertEquals(3, filter(list).size)
    }

    @Test
    fun pinnedFirstThenSelectedSort() {
        val list = listOf(
            item("a", title = "Beta", updatedAt = 300, rating = 5),
            item("b", title = "alpha", updatedAt = 100, rating = 1, pinned = true),
            item("c", title = "Gamma", updatedAt = 200, rating = 3)
        )
        assertEquals(listOf("b", "a", "c"), filter(list, sortBy = LibrarySort.RECENT))
        assertEquals(listOf("b", "a", "c"), filter(list, sortBy = LibrarySort.TITLE))
        assertEquals(listOf("b", "a", "c"), filter(list, sortBy = LibrarySort.RATING))
    }

    @Test
    fun titleSortIsCaseInsensitiveWithoutPinned() {
        val list = listOf(
            item("a", title = "banana"),
            item("b", title = "Apple"),
            item("c", title = "cherry")
        )
        assertEquals(listOf("b", "a", "c"), filter(list, sortBy = LibrarySort.TITLE))
    }

    @Test
    fun progressSortUsesFractionThenRecency() {
        val list = listOf(
            item("a", currentEp = 5, totalEp = 10, updatedAt = 100),
            item("b", currentEp = 9, totalEp = 10, updatedAt = 50),
            item("c", currentEp = 5, totalEp = 10, updatedAt = 200)
        )
        assertEquals(listOf("b", "c", "a"), filter(list, sortBy = LibrarySort.PROGRESS))
    }
}
