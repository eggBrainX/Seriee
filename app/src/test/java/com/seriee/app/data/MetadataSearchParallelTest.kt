package com.seriee.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Parallel metadata search: ordering, failure isolation, bounded fan-out. */
class MetadataSearchParallelTest {

    private fun result(source: String, id: String): MetadataResult = MetadataResult(
        source = source,
        sourceId = id,
        title = "T$id",
        posterUrl = "",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = listOf(1),
        streamCandidates = emptyList(),
    )

    @Test
    fun `results keep source priority order regardless of completion order`() = runBlocking {
        val results = runSearchSources(
            listOf(
                { delay(60); listOf(result("AniList", "1")) },
                { delay(30); listOf(result("TVMaze", "2")) },
                { listOf(result("TMDB", "3")) },
                { delay(10); listOf(result("OMDb", "4")) },
            )
        )
        assertEquals(listOf("AniList", "TVMaze", "TMDB", "OMDb"), results.map { it.source })
    }

    @Test
    fun `a failing source contributes nothing and does not fail the search`() = runBlocking {
        val results = runSearchSources(
            listOf(
                { throw IllegalStateException("HTTP 500") },
                { listOf(result("TVMaze", "2")) },
                { throw IllegalStateException("timeout") },
            )
        )
        assertEquals(listOf("TVMaze"), results.map { it.source })
    }

    @Test
    fun `all sources failing yields empty, not an exception`() = runBlocking {
        val results = runSearchSources(
            listOf(
                { throw IllegalStateException("down") },
                { emptyList() },
            )
        )
        assertTrue(results.isEmpty())
    }

    @Test
    fun `cancellation propagates instead of being swallowed as a source failure`() = runBlocking {
        try {
            runSearchSources(listOf({ throw CancellationException("cancelled") }))
            fail("expected CancellationException")
        } catch (_: CancellationException) {
            // expected
        }
    }

    @Test
    fun `bounded parallel map preserves order and caps concurrency`() = runBlocking {
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val out = (1..10).toList().mapBoundedParallel(3) { n ->
            val now = inFlight.incrementAndGet()
            maxInFlight.accumulateAndGet(now) { a, b -> maxOf(a, b) }
            delay(20)
            inFlight.decrementAndGet()
            n * 2
        }
        assertEquals((1..10).map { it * 2 }, out)
        assertTrue("max concurrency ${maxInFlight.get()} exceeds bound", maxInFlight.get() <= 3)
        assertTrue("expected actual parallelism", maxInFlight.get() > 1)
    }

    @Test
    fun `streaming search publishes fast sources first and names pending ones`() = runBlocking {
        val snapshots = mutableListOf<Pair<List<String>, List<String>>>()
        val results = runSearchSourcesStreaming(
            listOf(
                "AniList" to { delay(60); listOf(result("AniList", "1")) },
                "TVMaze" to { listOf(result("TVMaze", "2")) },
                "OMDb" to { throw IllegalStateException("down") },
            )
        ) { partial, pending ->
            synchronized(snapshots) { snapshots += partial.map { it.source } to pending }
        }
        // Final order is still source-priority order.
        assertEquals(listOf("AniList", "TVMaze"), results.map { it.source })
        // A fast source was published before the slow one finished, with
        // the slow source named as pending; the failing source left the
        // pending list without contributing results.
        assertTrue(
            "no early snapshot with AniList pending: $snapshots",
            snapshots.any { (sources, pending) -> sources == listOf("TVMaze") && "AniList" in pending }
        )
        assertEquals(listOf("AniList", "TVMaze") to emptyList<String>(), snapshots.last())
    }

    @Test
    fun `tvmaze poster prefers medium and falls back to original`() {
        assertEquals(
            "https://img/medium.jpg",
            tvmazePosterUrl(TvmazeImageDto(original = "https://img/original.jpg", medium = "https://img/medium.jpg")),
        )
        assertEquals(
            "https://img/original.jpg",
            tvmazePosterUrl(TvmazeImageDto(original = "https://img/original.jpg", medium = null)),
        )
        assertEquals(
            "https://img/original.jpg",
            tvmazePosterUrl(TvmazeImageDto(original = "https://img/original.jpg", medium = " ")),
        )
        assertEquals("", tvmazePosterUrl(null))
        assertEquals("", tvmazePosterUrl(TvmazeImageDto()))
    }
}
