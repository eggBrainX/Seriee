package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Room write/read amplification guards: a reorder must not rewrite payloads,
 * and listing / single-title reads must not parse the whole library.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryRoomPerfTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dao get() = SerieeDatabase.get(context).dao()

    private fun item(id: String, ep: Int = 0) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "poster-$id",
        currentEp = ep, totalEp = 20, pinned = id == "2",
        updatedAt = 1_000L + id.toLong(),
    )

    @Test
    fun `reorder updates positions without rewriting payloads`() {
        val repo = SerieeRepository(context)
        val items = listOf(item("1"), item("2"), item("3"))
        repo.saveItems(items)

        // Plant a sentinel payload directly in Room. If the reorder below
        // re-serializes item 3, the sentinel is overwritten; a position-only
        // column update leaves it byte-identical.
        val sentinel = """{"sentinel":true}"""
        val row3 = dao.items().first { it.id == "3" }
        dao.upsertItems(listOf(row3.copy(payload = sentinel)))

        // Move item 3 to the top: every position shifts, no content changes.
        repo.saveItems(listOf(items[2], items[0], items[1]))

        val rows = dao.items()
        assertEquals(listOf("3", "1", "2"), rows.map { it.id })
        assertEquals(listOf(0, 1, 2), rows.map { it.position })
        assertEquals(sentinel, rows.first { it.id == "3" }.payload)
    }

    @Test
    fun `content change still rewrites the payload`() {
        val repo = SerieeRepository(context)
        val items = listOf(item("1", ep = 1), item("2"))
        repo.saveItems(items)
        val sentinel = """{"sentinel":true}"""
        val row1 = dao.items().first { it.id == "1" }
        dao.upsertItems(listOf(row1.copy(payload = sentinel)))

        repo.saveItems(listOf(items[0].copy(currentEp = 9), items[1]))

        val payload = dao.items().first { it.id == "1" }.payload
        assertTrue(payload != sentinel)
        assertEquals(9, repo.loadItem("1")?.currentEp)
    }

    @Test
    fun `insert at top does not rewrite shifted payloads`() {
        val repo = SerieeRepository(context)
        val items = listOf(item("1"), item("2"))
        repo.saveItems(items)
        val sentinel = """{"sentinel":true}"""
        dao.upsertItems(dao.items().map { it.copy(payload = sentinel) })

        repo.saveItems(listOf(item("9")) + items)

        val rows = dao.items()
        assertEquals(listOf("9", "1", "2"), rows.map { it.id })
        assertEquals(sentinel, rows.first { it.id == "1" }.payload)
        assertEquals(sentinel, rows.first { it.id == "2" }.payload)
    }

    @Test
    fun `summaries project columns in library order`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("2"), item("1")))

        val summaries = repo.loadItemSummaries()
        assertEquals(listOf("2", "1"), summaries.map { it.id })
        assertEquals(listOf(0, 1), summaries.map { it.position })
        assertEquals("T2", summaries[0].title)
        assertEquals(WatchStatus.Watching.name, summaries[0].status)
        assertEquals(MediaType.Series.name, summaries[0].type)
        assertEquals(true, summaries[0].pinned)
        assertEquals(1_002L, summaries[0].updatedAt)
        assertEquals(2, dao.itemCount())
    }

    @Test
    fun `summaries reflect a queued snapshot before it flushes`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1")))
        repo.saveItemsAsync(listOf(item("1"), item("2")))

        assertEquals(listOf("1", "2"), repo.loadItemSummaries().map { it.id })
        repo.flushPendingWrites()
        assertEquals(listOf("1", "2"), dao.itemSummaries().map { it.id })
    }

    @Test
    fun `loadItem returns one title and null for unknown ids`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1", ep = 3), item("2", ep = 5)))

        assertEquals(5, repo.loadItem("2")?.currentEp)
        assertNull(repo.loadItem("missing"))
        assertEquals(0, dao.historyCount())
    }

    @Test
    fun `loadItem sees a queued snapshot`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1", ep = 1)))
        repo.saveItemsAsync(listOf(item("1", ep = 7)))

        assertEquals(7, repo.loadItem("1")?.currentEp)
        repo.flushPendingWrites()
    }
}
