package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AniListSyncProgressTest {

    private fun item(
        type: MediaType = MediaType.Series,
        season: Int = 2,
        currentEp: Int = 17,
        totalEp: Int = 36,
        seasons: List<Season> = listOf(Season(1, 12, 12), Season(2, 5, 24))
    ) = MediaItem(
        id = "x", title = "X", type = type, status = WatchStatus.Watching,
        poster = "", season = season, currentEp = currentEp, totalEp = totalEp,
        seasons = seasons, source = "AniList", sourceId = "42"
    )

    @Test
    fun `multi-season push sends active season progress, not the total`() {
        assertEquals(17, item().watchedEpisodes)
        assertEquals(5, AniListSyncClient.progressFor(item()))
    }

    @Test
    fun `progress is capped at the season total`() {
        val over = item(seasons = listOf(Season(1, 12, 12), Season(2, 30, 24)))
        assertEquals(24, AniListSyncClient.progressFor(over))
    }

    @Test
    fun `linked season wins over the active season`() {
        // Active season is 2 (5/24) but the AniList entry is season 1.
        val linked = item().copy(linkedSeason = 1)
        assertEquals(12, AniListSyncClient.progressFor(linked))
        assertEquals(WatchStatus.Completed, AniListSyncClient.statusForItem(linked))
    }

    @Test
    fun `linked season status derives from that season only`() {
        val watching = item(seasons = listOf(Season(1, 12, 12), Season(2, 5, 24)))
            .copy(linkedSeason = 2, status = WatchStatus.Completed)
        assertEquals(5, AniListSyncClient.progressFor(watching))
        assertEquals(WatchStatus.Watching, AniListSyncClient.statusForItem(watching))
        val planned = item(seasons = listOf(Season(1, 0, 12), Season(2, 5, 24)))
            .copy(linkedSeason = 1)
        assertEquals(WatchStatus.PlanToWatch, AniListSyncClient.statusForItem(planned))
        // Explicit Dropped/OnHold always win; unset keeps item status.
        assertEquals(
            WatchStatus.Dropped,
            AniListSyncClient.statusForItem(linkedDropped())
        )
        assertEquals(WatchStatus.Watching, AniListSyncClient.statusForItem(item()))
    }

    private fun linkedDropped() = item().copy(
        linkedSeason = 1, status = WatchStatus.Dropped
    )

    @Test
    fun `stale linked season yields no progress to push`() {
        // Season 9 was deleted: pushing the active season's progress
        // would write it to the season-9 AniList entry.
        val stale = item().copy(linkedSeason = 9)
        assertNull(AniListSyncClient.progressFor(stale))
        assertFalse(AniListSyncClient.pushItem("token", stale))
    }

    @Test
    fun `unknown season total keeps raw progress`() {
        val unknown = item(seasons = listOf(Season(1, 12, 0))).copy(linkedSeason = 1)
        assertEquals(12, AniListSyncClient.progressFor(unknown))
    }

    @Test
    fun `unrated push sends no score at all`() {
        assertNull(AniListSyncClient.scoreForPush(0))
        assertEquals(8.0, AniListSyncClient.scoreForPush(4)!!, 0.0)
        val unrated = AniListSyncClient.pushRequestBody(42, 5, WatchStatus.Watching, 0)
        assertFalse(unrated.contains("score"))
        val rated = AniListSyncClient.pushRequestBody(42, 5, WatchStatus.Watching, 4)
        assertTrue(rated.contains("score"))
    }

    @Test
    fun `completed item never downgrades to planning via linked season`() {
        val done = item(
            seasons = listOf(Season(1, 12, 12), Season(2, 0, 0)),
            currentEp = 12, totalEp = 12,
        ).copy(linkedSeason = 2, status = WatchStatus.Completed)
        assertEquals(WatchStatus.Completed, AniListSyncClient.statusForItem(done))
    }

    @Test
    fun `pushItem guards untrusted and foreign linkage`() {
        assertFalse(AniListSyncClient.pushItem("", item()))
        assertFalse(AniListSyncClient.pushItem("token", item().copy(sourceTrusted = false)))
        assertFalse(AniListSyncClient.pushItem("token", item().copy(source = "TMDB")))
    }

    @Test
    fun `stale linked season derives no status`() {
        // Season 9 is no longer tracked and the active season (2) is
        // complete: deriving from it would push COMPLETED to the
        // AniList entry that represented season 9. Item status wins.
        val stale = item(
            seasons = listOf(Season(1, 12, 12), Season(2, 24, 24)),
        ).copy(linkedSeason = 9, status = WatchStatus.Watching)
        assertEquals(WatchStatus.Watching, AniListSyncClient.statusForItem(stale))
    }

    @Test
    fun `single season and movie keep their progress`() {
        val single = item(season = 1, currentEp = 7, totalEp = 12, seasons = listOf(Season(1, 7, 12)))
        assertEquals(7, AniListSyncClient.progressFor(single))
        val movie = item(type = MediaType.Movie, season = 1, currentEp = 1, totalEp = 1, seasons = emptyList())
        assertEquals(1, AniListSyncClient.progressFor(movie))
    }
}
