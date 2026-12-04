package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
    fun `history async save round-trips`() {
        val repo = SerieeRepository(context)
        val events = listOf(WatchEvent("1", "T", MediaType.Series, 1, 4, 1, 1_000L))
        repo.saveHistoryAsync(events)
        assertEquals(events, repo.loadHistory())
        repo.flushPendingWrites()
        assertEquals(events, SerieeRepository(context).loadHistory())
    }
}
