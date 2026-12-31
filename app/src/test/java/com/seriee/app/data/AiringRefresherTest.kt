package com.seriee.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure selection/merge rules behind the once-per-open airing refresh. */
class AiringRefresherTest {

    private val NOW = 1_800_000_000_000L

    private fun info(
        airing: Boolean = true,
        started: Boolean = true,
        nextEpisode: Int? = 9,
        nextAirAt: Long? = NOW + 86_400_000,
    ): AiringInfo = AiringInfo(airing = airing, airingStarted = started, nextEpisode = nextEpisode, nextAirAt = nextAirAt)

    private fun aniItem(id: String): MediaItem = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", source = "AniList", sourceId = id,
    )

    private fun tvmazeItem(id: String, nextAirAt: Long? = null, checkedAt: Long = 0L): MediaItem =
        aniItem(id).copy(source = "TVMaze", nextAirAt = nextAirAt, airingCheckedAt = checkedAt)

    @Test
    fun `ani list ids are chunked by fifty`() {
        var calls = 0
        val refresher = AiringRefresher(
            fetchAniList = { ids -> calls++; ids.associateWith { info() } },
            fetchTvmaze = { null },
            now = { NOW },
        )
        runBlocking { refresher.refresh((1..51).map { aniItem("$it") }) }
        assertEquals(2, calls)
    }

    @Test
    fun `freshly checked anilist items are not re-hit`() {
        val fresh = aniItem("1").copy(
            airingCheckedAt = NOW - 60_000,
            nextAirAt = NOW + 86_400_000,
        )
        val overdue = aniItem("2").copy(
            airingCheckedAt = NOW - 60_000,
            nextAirAt = NOW - 1,
        )
        val stale = aniItem("3").copy(
            airingCheckedAt = NOW - 13 * 60 * 60 * 1000L,
            nextAirAt = NOW + 86_400_000,
        )
        val requested = mutableListOf<String>()
        val refresher = AiringRefresher(
            fetchAniList = { ids -> requested += ids; emptyMap() },
            fetchTvmaze = { null },
            now = { NOW },
        )
        runBlocking { refresher.refresh(listOf(fresh, overdue, stale)) }
        // Oldest-checked first (hunt10 L6 rotation): stale before overdue.
        assertEquals(listOf("3", "2"), requested)
    }

    @Test
    fun `non numeric anilist ids are skipped`() {
        val refresher = AiringRefresher(
            fetchAniList = { ids -> ids.forEach { id -> assertTrue(id.toIntOrNull() != null) }; emptyMap() },
            fetchTvmaze = { null },
            now = { NOW },
        )
        val result = runBlocking { refresher.refresh(listOf(aniItem("S3"), aniItem("12"), aniItem("X"))) }
        assertTrue(result.updates.isEmpty())
    }

    @Test
    fun `only returned ids are stamped`() {
        val refresher = AiringRefresher(
            fetchAniList = { mapOf("1" to info()) },
            fetchTvmaze = { null },
            now = { NOW },
        )
        val result = runBlocking { refresher.refresh(listOf(aniItem("1"), aniItem("2"))) }
        assertEquals(setOf("1"), result.updates.keys)
        assertNotNull(result.updates["1"])
        assertEquals(NOW, result.checkedAt)
    }

    @Test
    fun `tv maze is limited to ten stale shows`() {
        val stale = (1..12).map { tvmazeItem("S$it", nextAirAt = NOW - 1) }
        val ids = mutableListOf<String>()
        val refresher = AiringRefresher(
            fetchAniList = { emptyMap() },
            fetchTvmaze = { id -> synchronized(ids) { ids.add(id) }; AiringInfo(airing = false, airingStarted = true) },
            now = { NOW },
        )
        runBlocking { refresher.refresh(stale) }
        assertEquals(10, ids.size)
    }

    @Test
    fun `stale shows are fetched before fresh ones`() {
        val items = listOf(
            tvmazeItem("A", nextAirAt = NOW - 1, checkedAt = NOW),
            tvmazeItem("B", nextAirAt = NOW + 1000, checkedAt = NOW), // fresh: skipped
            tvmazeItem("C", nextAirAt = null, checkedAt = 0L),         // never checked: included
        )
        val fetched = mutableListOf<String>()
        val refresher = AiringRefresher(
            fetchAniList = { emptyMap() },
            fetchTvmaze = { id -> synchronized(fetched) { fetched.add(id) }; null },
            now = { NOW },
        )
        runBlocking { refresher.refresh(items) }
        // Fetches run with bounded parallelism, so invocation order is not
        // guaranteed; selection (stale in, fresh out) is what matters.
        assertEquals(setOf("A", "C"), fetched.toSet())
    }

    @Test
    fun `tv maze fetches overlap but stay within the parallelism bound`() {
        val inFlight = java.util.concurrent.atomic.AtomicInteger(0)
        val maxInFlight = java.util.concurrent.atomic.AtomicInteger(0)
        val refresher = AiringRefresher(
            fetchAniList = { emptyMap() },
            fetchTvmaze = {
                val now = inFlight.incrementAndGet()
                maxInFlight.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                kotlinx.coroutines.delay(30)
                inFlight.decrementAndGet()
                AiringInfo(airing = false, airingStarted = true)
            },
            now = { NOW },
        )
        val stale = (1..10).map { tvmazeItem("S$it", nextAirAt = NOW - 1) }
        val result = runBlocking { refresher.refresh(stale) }
        assertEquals(10, result.updates.size)
        assertTrue("max concurrency ${maxInFlight.get()} exceeds bound", maxInFlight.get() <= 4)
        assertTrue("expected actual parallelism", maxInFlight.get() > 1)
    }

    @Test
    fun `repair applies only to refreshed items`() {
        val item = aniItem("1").copy(status = WatchStatus.ComingSoon, airing = false, nextAirAt = null, releaseDate = null)
        val applied = AiringApply.apply(listOf(item), AiringRefreshResult(mapOf("1" to info(airing = true, started = true)), NOW))
        assertEquals(WatchStatus.Watching, applied.items.single().status)
        assertTrue(applied.repairedIds.contains("1"))
        assertTrue(applied.changed)
    }

    @Test
    fun `editing during refresh is not overwritten`() {
        val snapshot = aniItem("1")
        val latest = snapshot.copy(currentEp = 5, title = "Edited")
        val applied = AiringApply.apply(listOf(latest), AiringRefreshResult(mapOf("1" to info()), NOW))
        assertEquals(5, applied.items.single().currentEp)
        assertEquals("Edited", applied.items.single().title)
        assertEquals(9, applied.items.single().nextEpisode)
    }

    @Test
    fun `states of unfinished repairs are idempotent`() {
        val repaired = AiringRules.withAiring(aniItem("1"), info(), NOW).copy(status = WatchStatus.Watching, releaseDate = null, reminderEnabled = false)
        val applied = AiringApply.apply(listOf(repaired), AiringRefreshResult(mapOf("1" to info(airing = true, started = true)), NOW))
        assertTrue(applied.repairedIds.isEmpty())
        assertFalse(applied.changed)
    }

    @Test
    fun `metadata updates replace stored fields without touching progress`() {
        val item = aniItem("1").copy(currentEp = 7)
        val applied = AiringApply.apply(listOf(item), AiringRefreshResult(mapOf("1" to info(nextEpisode = 9)), NOW))
        val out = applied.items.single()
        assertEquals(9, out.nextEpisode)
        assertEquals(7, out.currentEp)
        assertEquals(NOW, out.airingCheckedAt)
    }

    @Test
    fun `an overdue stored next airing is reconstructed as the last aired episode`() {
        // Stored before the airing; refresh runs after it, source advances next*.
        val airedAt = NOW - 3_600_000L
        val item = aniItem("1").copy(
            nextEpisode = 8, nextEpisodeSeason = 1, nextAirAt = airedAt,
        )
        // Source now reports episode 9 as the next future airing.
        val applied = AiringApply.apply(
            listOf(item),
            AiringRefreshResult(mapOf("1" to info(nextEpisode = 9, nextAirAt = NOW + 86_400_000)), NOW),
        )
        val out = applied.items.single()
        // next airing advanced...
        assertEquals(9, out.nextEpisode)
        assertEquals(NOW + 86_400_000, out.nextAirAt)
        // ...and the episode that just aired is recorded.
        assertEquals(8, out.lastAiredEpisode)
        assertEquals(1, out.lastAiredEpisodeSeason)
        assertEquals(airedAt, out.lastAiredAt)
    }

    @Test
    fun `a future stored next airing is not treated as already aired`() {
        val item = aniItem("1").copy(nextEpisode = 8, nextEpisodeSeason = 1, nextAirAt = NOW + 86_400_000)
        val applied = AiringApply.apply(
            listOf(item),
            AiringRefreshResult(mapOf("1" to info(nextEpisode = 8, nextAirAt = NOW + 86_400_000)), NOW),
        )
        val out = applied.items.single()
        assertNull(out.lastAiredAt)
        assertNull(out.lastAiredEpisode)
    }

    @Test
    fun `duplicate and leading-zero anilist ids all receive the update`() {
        val dupA = aniItem("a").copy(sourceId = "123")
        val dupB = aniItem("b").copy(sourceId = "0123")
        val other = aniItem("c").copy(source = "TVMaze", sourceId = "123", airingCheckedAt = NOW)
        val refresher = AiringRefresher(
            fetchAniList = { ids -> ids.associateWith { info() } },
            fetchTvmaze = { null },
            now = { NOW },
        )
        val result = runBlocking { refresher.refresh(listOf(dupA, dupB, other)) }
        assertEquals(setOf("a", "b"), result.updates.keys)
    }

    @Test
    fun `releasing without next episode counts as started`() {
        val hiatus = airingFromAniList("RELEASING", null, null, null)
        assertTrue(hiatus.airing)
        assertTrue(hiatus.airingStarted)
        val premiere = airingFromAniList("RELEASING", 1, NOW + 86_400_000, null)
        assertFalse(premiere.airingStarted)
        val futureStart = airingFromAniList(
            "RELEASING", null, null, System.currentTimeMillis() + 86_400_000
        )
        assertFalse(futureStart.airingStarted)
    }
}
