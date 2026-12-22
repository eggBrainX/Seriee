package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hunt round 7 (issue #555): the write-behind failure banner must not
 * stick after the failed snapshot is superseded, and a new snapshot
 * gets a fresh retry budget.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Hunt7WriteBehindTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun item(id: String, ep: Int) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = ep, totalEp = 20,
    )

    @After
    fun tearDown() {
        SerieeRepository.storageFailureInjectorForTest = null
        SerieeRepository.writeRetryBaseDelayMsForTest = null
    }

    private fun awaitFailure(repo: SerieeRepository) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!repo.writeFailure.value && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue("write failure must surface", repo.writeFailure.value)
    }

    private fun failItemsWrites() {
        SerieeRepository.writeRetryBaseDelayMsForTest = 1L
        SerieeRepository.storageFailureInjectorForTest = { op ->
            if (op == "writeItems") throw IllegalStateException("disk full")
        }
    }

    @Test
    fun `restore superseding a failed snapshot clears the banner`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1", 1)))
        failItemsWrites()
        repo.saveItemsAsync(listOf(item("1", 2)))
        awaitFailure(repo)
        // Storage recovers; a restore replaces both stores. The banner
        // used to stay forever and Retry could not clear it.
        SerieeRepository.storageFailureInjectorForTest = null
        assertTrue(
            repo.saveRestoredData(listOf(item("9", 7)), emptyList(), null, null)
        )
        assertFalse(repo.writeFailure.value)
        repo.retryPendingWrites()
        assertTrue(repo.flushPendingWrites())
        assertFalse(repo.writeFailure.value)
        assertEquals(7, repo.loadItems().single().currentEp)
    }

    @Test
    fun `clear history superseding a failed history snapshot clears the banner`() {
        val repo = SerieeRepository(context)
        repo.saveHistory(
            listOf(WatchEvent("1", "T", MediaType.Series, 1, 4, 1, 1_000L))
        )
        SerieeRepository.writeRetryBaseDelayMsForTest = 1L
        SerieeRepository.storageFailureInjectorForTest = { op ->
            if (op == "writeHistory") throw IllegalStateException("disk full")
        }
        repo.saveHistoryAsync(
            listOf(WatchEvent("1", "T", MediaType.Series, 1, 5, 1, 2_000L))
        )
        awaitFailure(repo)
        SerieeRepository.storageFailureInjectorForTest = null
        repo.clearHistory()
        assertFalse(repo.writeFailure.value)
        assertTrue(repo.flushPendingWrites())
        assertFalse(repo.writeFailure.value)
        assertTrue(repo.loadHistory().isEmpty())
    }

    @Test
    fun `new snapshot after exhaustion gets fresh retries not instant failure`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1", 1)))
        failItemsWrites()
        repo.saveItemsAsync(listOf(item("1", 2)))
        awaitFailure(repo)
        // Slow the retry clock down so the fresh budget is observable:
        // the next edit must clear the banner while its own retries
        // run instead of inheriting the exhausted attempt count.
        SerieeRepository.writeRetryBaseDelayMsForTest = 60_000L
        repo.saveItemsAsync(listOf(item("1", 3)))
        assertFalse(
            "new snapshot must not instantly report exhausted failure",
            repo.writeFailure.value
        )
        // And once storage recovers the newest snapshot lands.
        SerieeRepository.storageFailureInjectorForTest = null
        SerieeRepository.writeRetryBaseDelayMsForTest = null
        assertTrue(repo.flushPendingWrites())
        assertEquals(3, SerieeRepository(context).loadItems().single().currentEp)
    }

    @Test
    fun `pending poster survives prune until released`() {
        // Delete-Undo protection (issue #555): an old local poster
        // registered pending must survive the ~200 ms prune; after the
        // Undo window expires and protection is released, prune
        // reclaims it.
        val dir = File(context.filesDir, "posters").apply { mkdirs() }
        val file = File(dir, "hunt7-undo.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(System.currentTimeMillis() - 60L * 60 * 1000)
        }
        PosterStore.registerPendingPoster("posters/hunt7-undo.jpg")
        PosterStore.pruneUnused(context, emptySet())
        assertTrue("poster must survive while Undo is offered", file.exists())
        PosterStore.releasePendingPoster("posters/hunt7-undo.jpg")
        PosterStore.pruneUnused(context, emptySet())
        assertFalse("poster must be reclaimed after release", file.exists())
    }
}
