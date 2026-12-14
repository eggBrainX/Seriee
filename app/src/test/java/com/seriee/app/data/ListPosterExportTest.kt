package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListPosterExportTest {

    private fun item(
        id: String,
        title: String = id,
        status: WatchStatus = WatchStatus.Watching,
        tags: List<String> = emptyList(),
        lists: List<String> = emptyList(),
        rating: Int = 0,
        pinned: Boolean = false,
        updatedAt: Long = 0L
    ) = MediaItem(
        id = id, title = title, type = MediaType.Series, status = status,
        poster = "", tags = tags, lists = lists, rating = rating,
        pinned = pinned, updatedAt = updatedAt
    )

    @Test
    fun customListMatchesCaseInsensitivelyAndTrims() {
        val items = listOf(
            item("a", lists = listOf(" Favourites ")),
            item("b", lists = listOf("favourites")),
            item("c", lists = listOf("Later"))
        )
        val out = listExportItems(items, ListExportSource.CustomList("FAVOURITES"))
        assertEquals(listOf("a", "b"), out.map { it.id }.sorted())
    }

    @Test
    fun statusAndTagSourcesFilter() {
        val items = listOf(
            item("a", status = WatchStatus.Completed, tags = listOf("Action")),
            item("b", status = WatchStatus.Watching, tags = listOf("action")),
            item("c", status = WatchStatus.Completed, tags = listOf("Drama"))
        )
        assertEquals(
            listOf("a", "c"),
            listExportItems(items, ListExportSource.Status(WatchStatus.Completed))
                .map { it.id }.sorted()
        )
        assertEquals(
            listOf("a", "b"),
            listExportItems(items, ListExportSource.Tag("ACTION")).map { it.id }.sorted()
        )
    }

    @Test
    fun orderingIsPinnedThenRatingThenRecentThenTitle() {
        val items = listOf(
            item("low", title = "Low", rating = 2, updatedAt = 99),
            item("pin", title = "Pin", rating = 0, pinned = true),
            item("best", title = "Best", rating = 5, updatedAt = 1),
            item("recent", title = "Recent", rating = 5, updatedAt = 50)
        )
        val out = listExportItems(items, ListExportSource.Status(WatchStatus.Watching))
        assertEquals(listOf("pin", "recent", "best", "low"), out.map { it.id })
    }

    @Test
    fun namesAreDistinctAndSorted() {
        val items = listOf(
            item("a", lists = listOf("Zeta", " alpha "), tags = listOf("Drama")),
            item("b", lists = listOf("ALPHA"), tags = listOf("action", "DRAMA"))
        )
        assertEquals(listOf("alpha", "Zeta"), listExportListNames(items))
        assertEquals(listOf("action", "Drama"), listExportTagNames(items))
    }

    @Test
    fun columnsScaleWithCount() {
        assertEquals(1, listPosterColumns(0))
        assertEquals(1, listPosterColumns(1))
        assertEquals(2, listPosterColumns(4))
        assertEquals(3, listPosterColumns(9))
        assertEquals(4, listPosterColumns(10))
        assertEquals(4, listPosterColumns(LIST_POSTER_MAX))
    }

    @Test
    fun textExportNumbersTitlesAndStars() {
        val text = buildListExportText(
            heading = "My list (2)",
            items = listOf(item("a", title = "Alpha", rating = 5), item("b", title = "Beta")),
            footer = "via Seriee"
        )
        assertTrue(text.startsWith("My list (2)\n\n1. Alpha ★★★★★"))
        assertTrue(text.contains("\n2. Beta\n"))
        assertTrue(text.endsWith("via Seriee"))
    }

    @Test
    fun textExportIsCappedForBinderWithTruncationNote() {
        // Hunt4 H: an uncapped EXTRA_TEXT crashed share with
        // TransactionTooLargeException on large libraries.
        val items = (1..5_000).map { item("id$it", title = "Title number $it with padding") }
        val text = buildListExportText(
            heading = "Big (5000)",
            items = items,
            footer = "via Seriee",
            truncatedNote = { omitted -> "...and $omitted more" },
            maxChars = 2_000,
        )
        assertTrue(text.length <= 2_000)
        assertTrue(text.contains("more"))
        assertTrue(text.endsWith("via Seriee"))
        assertTrue(text.contains("1. Title number 1"))
    }

    @Test
    fun textExportCapsSingleHostileTitle() {
        val text = buildListExportText(
            heading = "H",
            items = listOf(item("a", title = "x".repeat(50_000))),
            footer = "via Seriee",
            maxChars = 1_000,
        )
        assertTrue(text.length <= 1_000)
    }
}
