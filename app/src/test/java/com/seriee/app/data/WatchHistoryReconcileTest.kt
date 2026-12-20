package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Re-pointing history events whose item id vanished onto the library item now carrying the same title. */
class WatchHistoryReconcileTest {

    private fun item(
        id: String,
        title: String,
        type: MediaType = MediaType.Series,
        altTitles: List<String> = emptyList()
    ) = MediaItem(
        id = id,
        title = title,
        type = type,
        status = WatchStatus.Watching,
        poster = "",
        altTitles = altTitles
    )

    private fun event(
        itemId: String,
        title: String,
        type: MediaType = MediaType.Series,
        season: Int = 3,
        episode: Int = 10,
        count: Int = 1,
        watchedAt: Long
    ) = WatchEvent(
        itemId = itemId,
        title = title,
        type = type,
        season = season,
        episode = episode,
        count = count,
        watchedAt = watchedAt
    )

    @Test
    fun orphanEventIsRePointedAtUniqueTitleMatch() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(event("deleted", "The Apothecary Diaries Season 3", watchedAt = 10L))

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals("current", reconciled.single().itemId)
        // Everything else about the event survives so totals and ordering do not move.
        assertEquals(events.single().copy(itemId = "current"), reconciled.single())
    }

    @Test
    fun existingEventsAndUnmatchedOrphansAreUntouched() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("current", "Something Else", watchedAt = 20L),
            event("deleted", "Another Show", watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertSame(events, reconciled)
    }

    @Test
    fun ambiguousTitleMatchesAreLeftAlone() {
        val items = listOf(
            item("a", "The Apothecary Diaries Season 3"),
            item("b", "The Apothecary Diaries Season 3")
        )
        val events = listOf(event("deleted", "The Apothecary Diaries Season 3", watchedAt = 10L))

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals("deleted", reconciled.single().itemId)
    }

    @Test
    fun typeMustMatch() {
        val items = listOf(item("movie", "The Apothecary Diaries Season 3", type = MediaType.Movie))
        val events = listOf(event("deleted", "The Apothecary Diaries Season 3", type = MediaType.Series, watchedAt = 10L))

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals("deleted", reconciled.single().itemId)
    }

    @Test
    fun matchingIgnoresCaseWhitespaceAndAcceptsAltTitles() {
        val items = listOf(
            item(
                "current",
                "  The Apothecary Diaries   Season 3 ",
                altTitles = listOf("Kusuriya no Hitorigoto 3rd Season")
            )
        )
        val events = listOf(
            event("old1", "the apothecary diaries season 3", watchedAt = 20L),
            event("old2", "Kusuriya no Hitorigoto 3rd Season", watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals(listOf("current", "current"), reconciled.map { it.itemId })
    }

    @Test
    fun duplicatesExposedByTheRemapCollapse() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("deleted", "The Apothecary Diaries Season 3", count = 10, watchedAt = 10L),
            event("current", "The Apothecary Diaries Season 3", count = 10, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals(1, reconciled.size)
        assertEquals("current", reconciled.single().itemId)
    }

    @Test
    fun differentWatchTimesAreNotCollapsed() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("deleted", "The Apothecary Diaries Season 3", count = 10, watchedAt = 20L),
            event("current", "The Apothecary Diaries Season 3", count = 10, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals(2, reconciled.size)
        assertEquals(listOf("current", "current"), reconciled.map { it.itemId })
    }

    @Test
    fun emptyInputsAreSafe() {
        val items = listOf(item("current", "Show"))
        val events = listOf(event("deleted", "Show", watchedAt = 10L))

        assertEquals(events, WatchHistoryRules.reconcile(events, emptyList()))
        assertEquals(emptyList<WatchEvent>(), WatchHistoryRules.reconcile(emptyList(), items))
    }
}
