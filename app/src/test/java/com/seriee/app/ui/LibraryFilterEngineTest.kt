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
    fun ratingRangeExcludesUnratedWhenNarrowed() {
        val list = listOf(item("a", rating = 0), item("b", rating = 3), item("c", rating = 5))
        assertEquals(listOf("b"), filter(list, ratingMin = 1f, ratingMax = 4f))
        // Narrowed from the top only: unrated must not sneak in as "0 stars"
        // (#364) - 0-4 means rated titles up to 4.
        assertEquals(listOf("b"), filter(list, ratingMin = 0f, ratingMax = 4f))
        assertEquals(listOf("b", "c"), filter(list, ratingMin = 1f, ratingMax = 5f).sorted())
        // Full range keeps unrated titles.
        assertEquals(3, filter(list).size)
        assertEquals(3, filter(list, ratingMin = 0f, ratingMax = 5f).size)
    }

    @Test
    fun yearRangeExcludesUndatedTitlesWhenActiveAndHonoursSentinels() {
        val list = listOf(
            item("old", releaseYear = 1999),
            item("new", releaseYear = 2024),
            item("undated")
        )
        // An active range on either side excludes undated titles (#364):
        // they cannot be shown to fall inside it.
        assertEquals(setOf("new"), filter(list, yearMin = 2020f).toSet())
        assertEquals(setOf("old"), filter(list, yearMax = 2000f).toSet())
        assertEquals(
            setOf("old", "new"),
            filter(list, yearMin = 1990f, yearMax = 2030f).toSet()
        )
        // No year filter: undated titles pass.
        assertEquals(3, filter(list).size)
    }

    @Test
    fun statusCountsHonourOtherFiltersButNotStatusItself() {
        val list = listOf(
            item("a", title = "Alpha", status = WatchStatus.Watching, rating = 4),
            item("b", title = "Alpine", status = WatchStatus.Completed, rating = 4),
            item("c", title = "Beta", status = WatchStatus.Watching, rating = 0),
            item("d", title = "Alphabet", status = WatchStatus.Completed, rating = 2, type = MediaType.Movie)
        )
        // Search "alp" + rating narrowed to 3-5: only a and b survive the
        // other filters, so counts must reflect that, split by status.
        val counts = libraryStatusCounts(
            list, query = "alp", typeFilter = 0, tagFilter = null, listFilter = null,
            ratingMin = 3f, ratingMax = 5f, yearMin = 0f, yearMax = 0f
        )
        assertEquals(2, counts[LibraryFilter.All])
        assertEquals(1, counts[LibraryFilter.Watching])
        assertEquals(1, counts[LibraryFilter.Completed])
        assertEquals(0, counts[LibraryFilter.Dropped])
        // No other filters: counts cover the whole library.
        val all = libraryStatusCounts(
            list, query = "", typeFilter = 0, tagFilter = null, listFilter = null,
            ratingMin = 0f, ratingMax = 5f, yearMin = 0f, yearMax = 0f
        )
        assertEquals(4, all[LibraryFilter.All])
        assertEquals(2, all[LibraryFilter.Watching])
        assertEquals(2, all[LibraryFilter.Completed])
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
    fun manualSortKeepsStoredOrderWithoutPinnedPartition() {
        val list = listOf(
            item("a", title = "Beta", updatedAt = 300, pinned = false),
            item("b", title = "alpha", updatedAt = 100, pinned = true),
            item("c", title = "Gamma", updatedAt = 200)
        )
        // Drag order wins exactly; pinned does not jump the queue (#440).
        assertEquals(listOf("a", "b", "c"), filter(list, sortBy = LibrarySort.MANUAL))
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

    @Test
    fun paddedTagAndListValuesMatchTheirTrimmedChips() {
        // Hunt8 D4: chips are built trimmed, so the predicate trims too.
        val list = listOf(
            item("a", tags = listOf(" Action "), lists = listOf("  Faves")),
            item("b", tags = listOf("Drama"), lists = listOf("Other")),
        )
        assertEquals(listOf("a"), filter(list, tagFilter = "Action"))
        assertEquals(listOf("a"), filter(list, listFilter = "faves"))
        assertEquals(listOf("a"), filter(list, tagFilter = "  action "))
        assertEquals("Action", prunedNameFilter(" Action ", listOf("Action")))
        assertEquals(null, prunedNameFilter("Gone", listOf("Action")))
    }

    @Test
    fun shelfMoveOrderFollowsStatusSectionsNotCollectionRows() {
        // Hunt8 D7: Shelf renders status sections; moves swap there.
        val list = listOf(
            item("a", status = WatchStatus.Completed),
            item("b", status = WatchStatus.Watching),
            item("c", status = WatchStatus.Watching),
            item("d", status = WatchStatus.PlanToWatch),
        )
        // WatchStatus declaration order: Watching, Completed, PlanToWatch…
        assertEquals(
            listOf("b", "c", "a", "d"),
            shelfMoveOrder(list, { it.status }, { it.id }),
        )
    }

}
