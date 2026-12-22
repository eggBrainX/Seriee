package com.seriee.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** Streaming metadata search ordering + cancellation (hunt7 B7/B8). */
class SearchStreamingTest {

    private fun result(id: String) = MetadataResult(
        source = "AniList",
        sourceId = id,
        title = "Title $id",
        posterUrl = "",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = emptyList(),
        streamCandidates = emptyList(),
    )

    @Test
    fun snapshotsNeverPublishBackwards() = runBlocking {
        // Sources settle concurrently on a multi-thread dispatcher;
        // every published snapshot must extend the previous one and
        // the pending list must only shrink (hunt7 B7: an older
        // snapshot landing after a newer one flickered results back).
        repeat(25) {
            val snapshots = CopyOnWriteArrayList<Pair<List<String>, List<String>>>()
            val sources = (0 until 6).map { i ->
                "S$i" to suspend {
                    delay((i * 7 % 5).toLong())
                    listOf(result("r$i"))
                }
            }
            val all = withContext(Dispatchers.Default) {
                runSearchSourcesStreaming(sources) { results, pending ->
                    snapshots += results.map { it.sourceId } to pending
                }
            }
            assertEquals(6, snapshots.size)
            assertEquals((0 until 6).map { "r$it" }, all.map { it.sourceId })
            for (i in 1 until snapshots.size) {
                val (prevResults, prevPending) = snapshots[i - 1]
                val (results, pending) = snapshots[i]
                assertTrue(
                    "snapshot $i went backwards: $prevResults -> $results",
                    results.containsAll(prevResults) && results.size > prevResults.size,
                )
                assertTrue(
                    "pending grew: $prevPending -> $pending",
                    prevPending.containsAll(pending) && pending.size < prevPending.size,
                )
            }
            assertEquals(emptyList<String>(), snapshots.last().second)
        }
    }

    @Test
    fun cancellingStreamingSearchCancelsSources() = runBlocking {
        // Hunt7 B8: superseding a search cancels its sources instead
        // of letting them run to their timeouts.
        val started = CompletableDeferred<Unit>()
        var sourceCancelled = false
        val job = async(Dispatchers.Default) {
            runSearchSourcesStreaming(
                listOf(
                    "Slow" to suspend {
                        started.complete(Unit)
                        try {
                            delay(60_000)
                            listOf(result("late"))
                        } catch (e: CancellationException) {
                            sourceCancelled = true
                            throw e
                        }
                    },
                ),
            ) { _, _ -> }
        }
        started.await()
        job.cancel()
        try {
            job.await()
            fail("cancelled search must not complete normally")
        } catch (e: CancellationException) {
            // expected
        }
        assertTrue(sourceCancelled)
    }
}
