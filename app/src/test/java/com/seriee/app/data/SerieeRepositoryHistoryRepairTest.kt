package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * History repair runs under the repository write lock so the transform sees a
 * library snapshot from the same moment as the history it is repairing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryHistoryRepairTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun item(id: String, title: String) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
    )

    @Test
    fun `repair sees current items and persists the remapped history`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("current", "The Apothecary Diaries Season 3")))
        repo.saveHistory(
            listOf(
                WatchEvent(
                    itemId = "deleted",
                    title = "The Apothecary Diaries Season 3",
                    type = MediaType.Series,
                    season = 3,
                    episode = 10,
                    count = 10,
                    watchedAt = 1_800_000_000_000L,
                )
            )
        )

        val versionBefore = repo.loadHistoryWithVersion().second
        var seenItemIds: List<String> = emptyList()
        val repair = repo.repairHistory { history, items ->
            seenItemIds = items.map { it.id }
            WatchHistoryRules.reconcile(history, items).takeIf { it != history }
        }

        assertEquals(listOf("current"), seenItemIds)
        assertEquals(listOf("current"), repair.items.map { it.id })
        assertEquals(listOf("current"), repair.history.map { it.itemId })
        assertEquals(listOf("current"), repo.loadHistory().map { it.itemId })
        assertTrue(repair.historyVersion > versionBefore)

        // A second pass is a no-op: reconcile() returns the same list, so no
        // write and no version bump happen.
        val second = repo.repairHistory { history, items ->
            WatchHistoryRules.reconcile(history, items).takeIf { it != history }
        }
        assertEquals(repair.historyVersion, second.historyVersion)
        assertEquals(repair.history, second.history)
    }

    @Test
    fun `repair sees a queued item snapshot`() {
        val repo = SerieeRepository(context)
        repo.saveItemsAsync(listOf(item("current", "The Apothecary Diaries Season 3")))
        repo.saveHistory(
            listOf(
                WatchEvent(
                    itemId = "deleted",
                    title = "The Apothecary Diaries Season 3",
                    type = MediaType.Series,
                    season = 3,
                    episode = 10,
                    count = 10,
                    watchedAt = 1_800_000_000_000L,
                )
            )
        )

        val repair = repo.repairHistory { history, items ->
            WatchHistoryRules.reconcile(history, items).takeIf { it != history }
        }

        assertEquals(listOf("current"), repair.items.map { it.id })
        assertEquals(listOf("current"), repair.history.map { it.itemId })
    }
}
