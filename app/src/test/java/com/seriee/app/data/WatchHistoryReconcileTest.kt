package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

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
            event("old1", "the apothecary diaries season 3", episode = 10, watchedAt = 20L),
            event("old2", "Kusuriya no Hitorigoto 3rd Season", episode = 8, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals(listOf("current", "current"), reconciled.map { it.itemId })
    }

    @Test
    fun orphanCoveredByCurrentItemEventsIsDropped() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("deleted", "The Apothecary Diaries Season 3", count = 10, watchedAt = 20L),
            event("current", "The Apothecary Diaries Season 3", count = 10, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals(1, reconciled.size)
        assertEquals("current", reconciled.single().itemId)
        assertEquals(10L, reconciled.single().watchedAt)
    }

    @Test
    fun reAddedShowCountsItsEpisodesOnce() {
        // The screenshot case: yesterday's orphaned history (a 10-episode
        // jump plus S3 E9) and today's 10-episode mark on the re-added title
        // must total 10 episodes, not 21.
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("current", "The Apothecary Diaries Season 3", episode = 10, count = 10, watchedAt = 30L),
            event("deleted", "The Apothecary Diaries Season 3", episode = 10, count = 10, watchedAt = 20L),
            event("deleted", "The Apothecary Diaries Season 3", episode = 9, count = 1, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals(1, reconciled.size)
        assertEquals(10, reconciled.sumOf { it.count })
        assertEquals("current", reconciled.single().itemId)
    }

    @Test
    fun partiallyCoveredOrphanKeepsOnlyItsUncoveredEpisodes() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("current", "The Apothecary Diaries Season 3", episode = 5, count = 1, watchedAt = 20L),
            event("deleted", "The Apothecary Diaries Season 3", episode = 10, count = 10, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        val remaining = reconciled.filter { it.watchedAt == 10L }
            .map { it.episode to it.count }
            .toSet()
        assertEquals(setOf(4 to 4, 10 to 5), remaining)
        assertEquals(2, reconciled.count { it.watchedAt == 10L })
        assertEquals(10, reconciled.sumOf { it.count })
    }

    @Test
    fun middleCoverageSplitsOrphanAroundCoveredEpisodes() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("current", "The Apothecary Diaries Season 3", episode = 5, count = 1, watchedAt = 30L),
            event("deleted", "The Apothecary Diaries Season 3", episode = 10, count = 10, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        // Episode 5 stays on the current event; the orphan split into 1..4 and 6..10.
        val remaining = reconciled.filter { it.watchedAt == 10L }
            .map { it.episode to it.count }
            .toSet()
        assertEquals(setOf(4 to 4, 10 to 5), remaining)
        assertEquals(10, reconciled.sumOf { it.count })
    }

    @Test
    fun coverageSplitKeepsNonTouchingRangesSeparate() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("current", "The Apothecary Diaries Season 3", episode = 5, count = 3, watchedAt = 30L),
            event("deleted", "The Apothecary Diaries Season 3", episode = 6, count = 6, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        // Covered 3..5; orphan 1..6 leaves 1..2 and 6.
        val remaining = reconciled.filter { it.watchedAt == 10L }
            .map { it.episode to it.count }
            .toSet()
        assertEquals(setOf(2 to 2, 6 to 1), remaining)
        assertEquals(6, reconciled.sumOf { it.count })
    }

    @Test
    fun duplicateOrphanIdsCollapseToNewestCoverage() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("oldA", "The Apothecary Diaries Season 3", episode = 10, count = 10, watchedAt = 20L),
            event("oldB", "The Apothecary Diaries Season 3", episode = 10, count = 10, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals(1, reconciled.size)
        assertEquals("current", reconciled.single().itemId)
        assertEquals(20L, reconciled.single().watchedAt)
        assertEquals(10, reconciled.single().count)
    }

    @Test
    fun currentRewatchEventsSurviveAndOrphanKeepsUncoveredEpisodes() {
        // Current-ID events — including a genuine rewatch — are never modified
        // or removed. Coverage only trims the remapped orphan's overlapping
        // episodes (episode 1 is covered, 2..3 remain).
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("current", "The Apothecary Diaries Season 3", episode = 1, count = 1, watchedAt = 40L),
            event("current", "The Apothecary Diaries Season 3", episode = 1, count = 1, watchedAt = 30L),
            event("deleted", "The Apothecary Diaries Season 3", episode = 3, count = 3, watchedAt = 20L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        val currentEvents = reconciled.filter { it.watchedAt != 20L }
        assertEquals(listOf(40L, 30L), currentEvents.map { it.watchedAt })
        assertTrue(currentEvents.all { it.itemId == "current" && it.episode == 1 && it.count == 1 })
        val remapped = reconciled.single { it.watchedAt == 20L }
        assertEquals("current", remapped.itemId)
        assertEquals(3, remapped.episode)
        assertEquals(2, remapped.count)
        assertEquals(4, reconciled.sumOf { it.count })
    }

    @Test
    fun sameTimestampOrphansKeepOriginalOrder() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("oldA", "The Apothecary Diaries Season 3", episode = 10, count = 5, watchedAt = 20L),
            event("oldB", "The Apothecary Diaries Season 3", episode = 8, count = 8, watchedAt = 20L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        // First event wins the tie: it keeps 6..10, the second leaves 1..5.
        assertEquals(setOf(10 to 5, 5 to 5), reconciled.map { it.episode to it.count }.toSet())
        assertEquals(2, reconciled.size)
    }

    @Test
    fun titleMatchingIsLocaleIndependent() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            val items = listOf(item("current", "GIZEM"))
            val events = listOf(
                event("deleted", "gizem", episode = 1, count = 1, watchedAt = 10L)
            )

            assertEquals("current", WatchHistoryRules.reconcile(events, items).single().itemId)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun titleMatchingAnAliasAndAnotherPrimaryIsAmbiguous() {
        val items = listOf(
            item("a", "Alpha"),
            item("b", "Beta", altTitles = listOf("Alpha"))
        )
        val events = listOf(event("deleted", "Alpha", watchedAt = 10L))

        val reconciled = WatchHistoryRules.reconcile(events, items)

        assertEquals("deleted", reconciled.single().itemId)
    }

    @Test
    fun untouchedCurrentEventsAreNeverDedupedByRepair() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val events = listOf(
            event("current", "The Apothecary Diaries Season 3", episode = 1, count = 1, watchedAt = 20L),
            // Same key tuple but a different count: a genuine second watch,
            // not an exact duplicate, and untouched by the repair.
            event("current", "The Apothecary Diaries Season 3", episode = 1, count = 2, watchedAt = 20L),
            event("deleted", "The Apothecary Diaries Season 3", episode = 5, count = 5, watchedAt = 10L)
        )

        val reconciled = WatchHistoryRules.reconcile(events, items)

        val currentEvents = reconciled.filter { it.watchedAt == 20L }
        assertEquals(listOf(1 to 1, 1 to 2), currentEvents.map { it.episode to it.count })
        assertEquals("current", reconciled.single { it.watchedAt == 10L }.itemId)
    }

    @Test
    fun currentCoverageWinsInBothTimestampDirections() {
        val items = listOf(item("current", "The Apothecary Diaries Season 3"))
        val olderOrphan = WatchHistoryRules.reconcile(
            listOf(
                event("deleted", "The Apothecary Diaries Season 3", episode = 5, count = 5, watchedAt = 10L),
                event("current", "The Apothecary Diaries Season 3", episode = 5, count = 5, watchedAt = 20L)
            ),
            items
        )
        assertEquals(listOf("current"), olderOrphan.map { it.itemId })
        assertEquals(20L, olderOrphan.single().watchedAt)

        val newerOrphan = WatchHistoryRules.reconcile(
            listOf(
                event("deleted", "The Apothecary Diaries Season 3", episode = 5, count = 5, watchedAt = 30L),
                event("current", "The Apothecary Diaries Season 3", episode = 5, count = 5, watchedAt = 20L)
            ),
            items
        )
        // Current item owns its episode state; a covered orphan is dropped
        // whichever side of the current event's timestamp it sits on.
        assertEquals(listOf("current"), newerOrphan.map { it.itemId })
        assertEquals(20L, newerOrphan.single().watchedAt)
    }

    @Test
    fun emptyInputsAreSafe() {
        val items = listOf(item("current", "Show"))
        val events = listOf(event("deleted", "Show", watchedAt = 10L))

        assertEquals(events, WatchHistoryRules.reconcile(events, emptyList()))
        assertEquals(emptyList<WatchEvent>(), WatchHistoryRules.reconcile(emptyList(), items))
    }
}
