package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Async saves must be visible to every reader immediately and land on disk once flushed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryWriteBehindTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun item(id: String, ep: Int) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = ep, totalEp = 20,
    )

    @Test
    fun `async save is readable right away from any instance`() {
        val writer = SerieeRepository(context)
        val reader = SerieeRepository(context) // e.g. a widget's own instance
        val list = listOf(item("1", 3))
        writer.saveItemsAsync(list)
        assertEquals(list, reader.loadItems())
    }

    @Test
    fun `burst of async saves ends with the newest snapshot on disk`() {
        val repo = SerieeRepository(context)
        repeat(50) { repo.saveItemsAsync(listOf(item("1", it))) }
        repo.flushPendingWrites()
        // A fresh instance reads what actually reached SharedPreferences.
        assertEquals(49, SerieeRepository(context).loadItems().single().currentEp)
    }

    @Test
    fun `sync save supersedes a queued async snapshot`() {
        val repo = SerieeRepository(context)
        repo.saveItemsAsync(listOf(item("1", 1)))
        repo.saveItems(listOf(item("1", 2)))
        repo.flushPendingWrites()
        assertEquals(2, repo.loadItems().single().currentEp)
    }

    @Test
    fun `widget update applies on top of a queued ViewModel snapshot`() {
        // #169: the ViewModel queued an edit (item 2 pinned) that has not
        // flushed yet; the widget's atomic update must see that snapshot and
        // preserve it instead of overwriting it with a stale-based list.
        val vmRepo = SerieeRepository(context)
        val widgetRepo = SerieeRepository(context)
        vmRepo.saveItems(listOf(item("1", 3), item("2", 5)))
        vmRepo.saveItemsAsync(listOf(item("1", 3), item("2", 5).copy(pinned = true)))
        widgetRepo.updateItems { items ->
            items.map { if (it.id == "1") it.copy(currentEp = 4) else it }
        }
        vmRepo.flushPendingWrites()
        val stored = SerieeRepository(context).loadItems()
        assertEquals(4, stored.first { it.id == "1" }.currentEp)
        assertEquals(true, stored.first { it.id == "2" }.pinned)
    }

    @Test
    fun `conditional save fails after an external save and merge preserves both`() {
        // #169 sequence: ViewModel snapshot at version V, widget saves, the
        // ViewModel's version-checked save must refuse, then the three-way
        // merge keeps the widget increment and the ViewModel edit.
        val vmRepo = SerieeRepository(context)
        val widgetRepo = SerieeRepository(context)
        val base = listOf(item("1", 3), item("2", 5))
        vmRepo.saveItems(base)
        val (_, knownVersion) = vmRepo.loadItemsWithVersion()
        widgetRepo.updateItems { items ->
            items.map { if (it.id == "1") it.copy(currentEp = 4) else it }
        }
        val local = base.map { if (it.id == "2") it.copy(pinned = true) else it }
        assertEquals(null, vmRepo.saveItemsAsyncIfVersion(knownVersion, local))
        val (merged, _) = vmRepo.updateItemsAsync { remote ->
            LibraryMerge.mergeItems(base, local, remote)
        }
        assertEquals(4, merged.first { it.id == "1" }.currentEp)
        assertEquals(true, merged.first { it.id == "2" }.pinned)
        vmRepo.flushPendingWrites()
        val stored = SerieeRepository(context).loadItems()
        assertEquals(4, stored.first { it.id == "1" }.currentEp)
        assertEquals(true, stored.first { it.id == "2" }.pinned)
    }

    @Test
    fun `widget history append applies on top of a queued snapshot`() {
        val vmRepo = SerieeRepository(context)
        val widgetRepo = SerieeRepository(context)
        val queued = listOf(WatchEvent("2", "T2", MediaType.Series, 1, 1, 1, 2_000L))
        vmRepo.saveHistoryAsync(queued)
        widgetRepo.updateHistory { events ->
            events + WatchEvent("1", "T1", MediaType.Series, 1, 4, 1, 3_000L)
        }
        vmRepo.flushPendingWrites()
        assertEquals(2, SerieeRepository(context).loadHistory().size)
    }

    @Test
    fun `recordWatchToday from two instances does not double-count the day`() {
        val a = SerieeRepository(context)
        val b = SerieeRepository(context)
        val today = java.time.LocalDate.of(2026, 12, 10)
        a.recordWatchToday(today.minusDays(1))
        val afterWidget = b.recordWatchToday(today)
        val afterVm = a.recordWatchToday(today)
        assertEquals(2, afterWidget.streakDays)
        assertEquals(2, afterVm.streakDays)
        assertEquals(2, SerieeRepository(context).loadStreakDays())
    }

    @Test
    fun `concurrent flushes land the newest snapshot and return`() {
        val repo = SerieeRepository(context)
        repeat(50) { repo.saveItemsAsync(listOf(item("1", it))) }
        // Flush serializes on the writer thread; concurrent callers only
        // wait, so none of them may deadlock or lose the newest snapshot.
        val flushers = (1..4).map { Thread { repo.flushPendingWrites() } }
        flushers.forEach { it.start() }
        flushers.forEach { it.join(10_000) }
        assertEquals(49, SerieeRepository(context).loadItems().single().currentEp)
        // Flushing with nothing pending is a no-op that returns promptly.
        repo.flushPendingWrites()
    }

    @Test
    fun `cleared rating tombstone is visible before the async flush`() {
        // The stamped snapshot must be what read-your-writes (and thus
        // exports from VM state) serve; otherwise a same-process backup
        // omits deletedFields and a merge-restore resurrects the rating.
        val repo = SerieeRepository(context)
        val rated = item("1", 3).copy(rating = 4)
        repo.saveItems(listOf(rated))
        repo.saveItemsAsync(listOf(rated.copy(rating = 0)))
        val loaded = repo.loadItems().single()
        assertEquals(setOf(DeletedField.RATING), loaded.deletedFields.keys)
    }

    @Test
    fun `updateItems returns the stamped list`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1", 3).copy(rating = 4)))
        val (saved, _) = repo.updateItems { items ->
            items.map { it.copy(rating = 0) }
        }
        assertEquals(setOf(DeletedField.RATING), saved.single().deletedFields.keys)
    }

    @Test
    fun `failed sync save retains the snapshot and flush reports failure`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1", 1)))
        SerieeRepository.storageFailureInjectorForTest = { op ->
            if (op == "writeItems") throw IllegalStateException("disk full")
        }
        try {
            assertThrows(IllegalStateException::class.java) {
                repo.saveItems(listOf(item("1", 2)))
            }
            // The failed snapshot is retained, not discarded.
            assertEquals(2, repo.loadItems().single().currentEp)
            assertFalse(repo.flushPendingWrites())
            assertEquals(2, repo.loadItems().single().currentEp)
        } finally {
            SerieeRepository.storageFailureInjectorForTest = null
        }
        assertTrue(repo.flushPendingWrites())
        assertEquals(2, SerieeRepository(context).loadItems().single().currentEp)
    }

    @Test
    fun `history async save round-trips`() {
        val repo = SerieeRepository(context)
        val events = listOf(WatchEvent("1", "T", MediaType.Series, 1, 4, 1, 1_000L))
        repo.saveHistoryAsync(events)
        assertEquals(events, repo.loadHistory())
        repo.flushPendingWrites()
        assertEquals(events, SerieeRepository(context).loadHistory())
    }

    @Test
    fun `exhausted write retries surface failure and manual retry recovers`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1", 1)))
        SerieeRepository.writeRetryBaseDelayMsForTest = 1L
        SerieeRepository.storageFailureInjectorForTest = { op ->
            if (op == "writeItems") throw IllegalStateException("disk full")
        }
        try {
            repo.saveItemsAsync(listOf(item("1", 2)))
            // Automatic retries (1+2+4+8+16 ms at the test base) exhaust
            // and the failure becomes observable instead of silent.
            val deadline = System.currentTimeMillis() + 10_000
            while (!repo.writeFailure.value && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertTrue("write failure must surface", repo.writeFailure.value)
            // The snapshot is still retained for read-your-writes.
            assertEquals(2, repo.loadItems().single().currentEp)
        } finally {
            SerieeRepository.storageFailureInjectorForTest = null
            SerieeRepository.writeRetryBaseDelayMsForTest = null
        }
        // Manual retry (the banner action) lands the retained snapshot
        // and clears the failure.
        repo.retryPendingWrites()
        val deadline = System.currentTimeMillis() + 10_000
        while (repo.writeFailure.value && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertFalse(repo.writeFailure.value)
        assertTrue(repo.flushPendingWrites())
        assertEquals(2, SerieeRepository(context).loadItems().single().currentEp)
    }
}
