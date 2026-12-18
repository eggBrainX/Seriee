package com.seriee.app.shortcut

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.tile.NextEpisodeTileLogic
import com.seriee.app.ui.randomShortcutPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Issue #420: tile candidate selection + random shortcut eligibility. */
class ShortcutsTileTest {

    private fun item(
        id: String,
        status: WatchStatus = WatchStatus.Watching,
        currentEp: Int = 1,
        totalEp: Int = 12,
        type: MediaType = MediaType.Series,
    ) = MediaItem(
        id = id,
        title = "Title $id",
        type = type,
        status = status,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
    )

    private fun event(itemId: String, watchedAt: Long) = WatchEvent(
        itemId = itemId,
        title = "Title $itemId",
        type = MediaType.Series,
        season = 1,
        episode = 1,
        watchedAt = watchedAt,
    )

    @Test
    fun tileAdvancesMostRecentlyWatchedTitle() {
        val items = listOf(item("a"), item("b"))
        val history = listOf(event("a", 100), event("b", 200))
        assertEquals("b", NextEpisodeTileLogic.candidate(items, history)?.id)
        assertEquals(1 to 2, NextEpisodeTileLogic.nextEpisode(item("b")))
    }

    @Test
    fun tileFallsThroughFinishedOrDeletedLastTitle() {
        val items = listOf(
            item("a"),
            item("b", status = WatchStatus.Completed, currentEp = 12),
        )
        // Newest event is a deleted title, then the finished one, then a.
        val history = listOf(event("gone", 300), event("b", 200), event("a", 100))
        assertEquals("a", NextEpisodeTileLogic.candidate(items, history)?.id)
    }

    @Test
    fun tileHasNoCandidateWithoutWatchingProgress() {
        val items = listOf(item("a", status = WatchStatus.PlanToWatch, currentEp = 0))
        assertNull(NextEpisodeTileLogic.candidate(items, listOf(event("a", 100))))
        assertNull(NextEpisodeTileLogic.candidate(emptyList(), emptyList()))
    }

    @Test
    fun tileRedactsUnderEitherLock() {
        // Issue #462: device lock redacts exactly like the app lock,
        // even when a candidate exists.
        assertEquals(
            NextEpisodeTileLogic.TileMode.Locked,
            NextEpisodeTileLogic.tileMode(appLocked = false, deviceLocked = true, hasCandidate = true),
        )
        assertEquals(
            NextEpisodeTileLogic.TileMode.Locked,
            NextEpisodeTileLogic.tileMode(appLocked = true, deviceLocked = false, hasCandidate = true),
        )
        assertEquals(
            NextEpisodeTileLogic.TileMode.NothingToContinue,
            NextEpisodeTileLogic.tileMode(appLocked = false, deviceLocked = false, hasCandidate = false),
        )
        assertEquals(
            NextEpisodeTileLogic.TileMode.Ready,
            NextEpisodeTileLogic.tileMode(appLocked = false, deviceLocked = false, hasCandidate = true),
        )
    }

    @Test
    fun randomPickOnlyChoosesTitlesWithSomethingToWatch() {
        val items = listOf(
            item("done", status = WatchStatus.Completed, currentEp = 12),
            item("dropped", status = WatchStatus.Dropped),
            item("plan", status = WatchStatus.PlanToWatch, currentEp = 0),
            item("movie-done", status = WatchStatus.Watching, currentEp = 1, totalEp = 1, type = MediaType.Movie),
        )
        repeat(20) { seed ->
            assertEquals("plan", randomShortcutPick(items, Random(seed))?.id)
        }
        assertNull(randomShortcutPick(emptyList(), Random(1)))
        assertTrue(AppShortcuts.destinations.containsAll(setOf("add", "search", "tonight", "random")))
    }

    @Test
    fun tileTapAdvancesDisplayedTitleNotRecomputed() {
        // Hunt5 D-M9: history moved while the panel was open; the tap
        // still targets the title the subtitle named.
        assertEquals(
            "shown",
            NextEpisodeTileLogic.tapTargetId(
                displayedId = "shown", displayedLocked = false, recomputedId = "other",
            ),
        )
        // Locked subtitle named nothing: after unlock, compute fresh.
        assertEquals(
            "fresh",
            NextEpisodeTileLogic.tapTargetId(
                displayedId = null, displayedLocked = true, recomputedId = "fresh",
            ),
        )
        // "Nothing to continue" subtitle: tap opens the app.
        assertNull(
            NextEpisodeTileLogic.tapTargetId(
                displayedId = null, displayedLocked = false, recomputedId = "other",
            ),
        )
    }
}
