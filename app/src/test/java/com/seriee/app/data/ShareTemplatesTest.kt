package com.seriee.app.data

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Aggregation behind the Just finished / Top 5 this month cards (#424). */
class ShareTemplatesTest {

    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 20): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun item(
        id: String,
        title: String,
        status: WatchStatus = WatchStatus.Watching,
        rating: Int = 0,
        updatedAt: Long = 0L,
        type: MediaType = MediaType.Series
    ) = MediaItem(
        id = id,
        title = title,
        type = type,
        status = status,
        poster = "",
        rating = rating,
        updatedAt = updatedAt
    )

    private fun event(
        itemId: String,
        title: String,
        watchedAt: Long,
        count: Int = 1,
        episode: Int = 1,
        type: MediaType = MediaType.Series
    ) = WatchEvent(itemId, title, type, season = 1, episode = episode, count = count, watchedAt = watchedAt)

    @Test
    fun justFinishedPicksMostRecentCompletedByLastEvent() {
        val items = listOf(
            item("a", "Alpha", WatchStatus.Completed, updatedAt = at(2026, 12, 1)),
            item("b", "Beta", WatchStatus.Completed, updatedAt = at(2026, 11, 1)),
            item("c", "Gamma", WatchStatus.Watching, updatedAt = at(2026, 12, 12))
        )
        val history = listOf(
            event("a", "Alpha", at(2026, 12, 2)),
            event("b", "Beta", at(2026, 12, 10)),
            event("c", "Gamma", at(2026, 12, 12))
        )
        val finished = ShareTemplates.justFinished(items, history, now = at(2026, 12, 13))
        assertEquals("b", finished?.item?.id)
        assertEquals(at(2026, 12, 10), finished?.finishedAt)
    }

    @Test
    fun justFinishedFallsBackToUpdatedAtAndIgnoresFarFutureEvents() {
        val items = listOf(
            item("a", "Alpha", WatchStatus.Completed, updatedAt = at(2026, 12, 5)),
            item("b", "Beta", WatchStatus.Completed, updatedAt = at(2026, 12, 1))
        )
        val history = listOf(event("b", "Beta", at(2027, 6, 1)))
        val finished = ShareTemplates.justFinished(items, history, now = at(2026, 12, 13))
        assertEquals("a", finished?.item?.id)
    }

    @Test
    fun justFinishedNullWhenNothingCompleted() {
        assertNull(
            ShareTemplates.justFinished(
                listOf(item("a", "Alpha")), emptyList(), now = at(2026, 12, 13)
            )
        )
    }

    @Test
    fun topThisMonthRanksByCountThenRecencyAndCapsAtFive() {
        val items = (1..7).map { item("id$it", "Title $it", rating = it % 6) }
        val history = mutableListOf<WatchEvent>()
        // Title 1: 3 episodes; Title 2: 5 (jump count); Title 3: 5 newer;
        // Titles 4-7: 1 each at increasing times.
        history += event("id1", "Title 1", at(2026, 12, 2), count = 3)
        history += event("id2", "Title 2", at(2026, 12, 3), count = 5)
        history += event("id3", "Title 3", at(2026, 12, 9), count = 5)
        for (i in 4..7) history += event("id$i", "Title $i", at(2026, 12, i))
        // Last month must not count.
        history += event("id7", "Title 7", at(2026, 11, 30), count = 99)

        val top = ShareTemplates.topThisMonth(items, history, now = at(2026, 12, 13), zone = zone)
        assertEquals(listOf("id3", "id2", "id1", "id7", "id6"), top.map { it.itemId })
        assertEquals(5, top[0].watchedCount)
        assertEquals(1, top[2].rating)
    }

    @Test
    fun topThisMonthKeepsDeletedTitleSnapshotAndMonthBoundaryUsesZone() {
        // 2026-12-01 00:30 Jakarta is still November in UTC.
        val history = listOf(
            event("gone", "Deleted Show", at(2026, 12, 1, hour = 0) + 30 * 60_000L, count = 2)
        )
        val top = ShareTemplates.topThisMonth(emptyList(), history, now = at(2026, 12, 13), zone = zone)
        assertEquals(1, top.size)
        assertEquals("Deleted Show", top[0].title)
        assertEquals(2, top[0].watchedCount)
        assertEquals(0, top[0].rating)
    }

    @Test
    fun topThisMonthEmptyWhenNothingWatched() {
        val history = listOf(event("a", "Alpha", at(2026, 11, 15)))
        assertEquals(
            emptyList<MonthlyTopTitle>(),
            ShareTemplates.topThisMonth(emptyList(), history, now = at(2026, 12, 13), zone = zone)
        )
    }
}
