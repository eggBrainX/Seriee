package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic scoring tests for smart Continue Watching (issue #394). */
class SmartContinueWatchingTest {

    private val now = 1_700_000_000_000L
    private val day = 86_400_000L

    private fun item(
        id: String,
        status: WatchStatus = WatchStatus.Watching,
        currentEp: Int = 3,
        totalEp: Int = 12,
        pinned: Boolean = false,
        lastAiredAt: Long? = null,
        lastAiredEpisode: Int? = null,
        forceUnknownAiredSeason: Boolean = false
    ) = MediaItem(
        id = id,
        title = id,
        type = MediaType.Series,
        status = status,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
        pinned = pinned,
        lastAiredAt = lastAiredAt,
        lastAiredEpisode = lastAiredEpisode,
        lastAiredEpisodeSeason = when {
            forceUnknownAiredSeason -> null
            lastAiredEpisode != null -> 1
            else -> null
        }
    )

    @Test
    fun `new unwatched episode outranks recently watched`() {
        val fresh = item("fresh", lastAiredAt = now - day, lastAiredEpisode = 4)
        val recent = item("recent")
        val ranked = SmartContinueWatching.rank(
            items = listOf(recent, fresh),
            lastWatchedAt = mapOf("recent" to now - day),
            streakAtRisk = false,
            now = now
        )
        assertEquals(listOf("fresh", "recent"), ranked.map { it.item.id })
        assertEquals(SmartReason.NewEpisode, ranked[0].reason)
        assertEquals(SmartReason.WatchedYesterday, ranked[1].reason)
    }

    @Test
    fun `already watched aired episode gives no new episode boost`() {
        val caughtUp = item("caught", currentEp = 4, lastAiredAt = now - day, lastAiredEpisode = 4)
        val (score, reason) = SmartContinueWatching.score(caughtUp, null, false, now)
        assertEquals(0.0, score, 0.001)
        assertEquals(SmartReason.None, reason)
    }

    @Test
    fun `caught up title with unknown aired season gets no new episode boost`() {
        // lastAiredEpisodeSeason is independently nullable (AniList
        // reconstruction can leave it unset): watched=4, aired ep=4 of
        // 12 must not read as "new episode" just because total is 12.
        val caughtUp = item(
            "caught", currentEp = 4,
            lastAiredAt = now - day, lastAiredEpisode = 4,
            forceUnknownAiredSeason = true,
        )
        val (score, reason) = SmartContinueWatching.score(caughtUp, null, false, now)
        assertEquals(0.0, score, 0.001)
        assertEquals(SmartReason.None, reason)
    }

    @Test
    fun `pinned boost applies but fresh episode still wins`() {
        val pinned = item("pinned", pinned = true)
        val fresh = item("fresh", lastAiredAt = now, lastAiredEpisode = 4)
        val ranked = SmartContinueWatching.rank(
            listOf(pinned, fresh), emptyMap(), streakAtRisk = false, now = now
        )
        assertEquals("fresh", ranked[0].item.id)
        assertEquals(SmartReason.Pinned, ranked[1].reason)
        assertTrue(ranked[1].score > 0.0)
    }

    @Test
    fun `streak boost only for watchable unfinished titles`() {
        val watching = item("watching")
        val completed = item("done", status = WatchStatus.Completed, currentEp = 12)
        val ranked = SmartContinueWatching.rank(
            listOf(completed, watching), emptyMap(), streakAtRisk = true, now = now
        )
        assertEquals("watching", ranked[0].item.id)
        assertEquals(SmartReason.KeepStreak, ranked[0].reason)
        assertEquals(0.0, ranked[1].score, 0.001)
    }

    @Test
    fun `almost done gets finishing boost and reason`() {
        val almost = item("almost", currentEp = 11, totalEp = 12)
        val (score, reason) = SmartContinueWatching.score(almost, null, false, now)
        assertTrue(score > 0.0)
        assertEquals(SmartReason.AlmostDone, reason)
    }

    @Test
    fun `ties keep manual order and ranking is deterministic`() {
        val items = listOf(item("a"), item("b"), item("c"))
        val first = SmartContinueWatching.rank(items, emptyMap(), false, now)
        val second = SmartContinueWatching.rank(items, emptyMap(), false, now)
        assertEquals(listOf("a", "b", "c"), first.map { it.item.id })
        assertEquals(first, second)
    }

    @Test
    fun `older signals decay below newer ones`() {
        val oldFresh = item("old", lastAiredAt = now - 6 * day, lastAiredEpisode = 4)
        val watchedToday = item("today")
        val ranked = SmartContinueWatching.rank(
            listOf(oldFresh, watchedToday),
            mapOf("today" to now - 3_600_000L),
            streakAtRisk = false,
            now = now
        )
        assertEquals("today", ranked[0].item.id)
        assertEquals(SmartReason.WatchedToday, ranked[0].reason)
    }

    @Test
    fun `future timestamps are ignored`() {
        val future = item("future", lastAiredAt = now + day, lastAiredEpisode = 4)
        val (score, _) = SmartContinueWatching.score(future, now + day, false, now)
        assertEquals(0.0, score, 0.001)
    }
}
